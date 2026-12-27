"""
Gewichte der Netze (Segmentierung, Encoder, Decoder) aus homrs ONNX-Dateien in das Format des eigenen Rechenkerns
(app/src/main/cpp/netz_kern.h) schreiben: große Gewichte in halber Genauigkeit, erste Faltung/Bias/Normierung in float32.

    python tools/make_netz.py <ordner mit homr-onnx> <zielordner>
"""
import glob
import os
import struct
import sys

import numpy as np
import onnx
from onnx import numpy_helper


def put(f, name, a, genau=False):
    a = np.asarray(a, np.float32).ravel()
    d = a.astype("<f4" if genau else "<f2").tobytes()
    f.write(name.encode().ljust(32, b"\0") + struct.pack("<q", -a.size if genau else a.size))
    f.write(d.ljust((len(d) + 63) // 64 * 64, b"\0"))


def put8(f, name, a):
    """ganzzahlige Gewichte unverändert"""
    a = np.asarray(a, np.int8).ravel()
    f.write(name.encode().ljust(32, b"\0") + struct.pack("<q", a.size))
    f.write(a.tobytes().ljust((a.size + 63) // 64 * 64, b"\0"))


def segnet(src, dst):
    g = onnx.load(src).graph
    init = {i.name: numpy_helper.to_array(i) for i in g.initializer}
    conv = [(init[n.input[1]], init[n.input[2]]) for n in g.node if n.op_type == "Conv"]
    assert len(conv) == 31
    mean, std = (init[n.input[1]].reshape(3) for n in g.node[:2])
    it = iter(conv)
    with open(dst, "wb") as f:
        f.write(b"NTZ1seg\0")
        w, b = next(it)
        ws = w / std.reshape(1, 3, 1, 1)
        put(f, "conv1.w", ws.sum(1), True); put(f, "conv1.b", b, True)
        put(f, "conv1.r", -(ws * mean.reshape(1, 3, 1, 1)).sum(1), True)
        for s in range(4):
            for c in range(4):
                w, b = next(it)
                put(f, f"l{s}.{c}.w", w); put(f, f"l{s}.{c}.b", b, True)
                if c == 0 and s > 0:
                    zwei = next(it)  # im Graphen steht conv2 vor der Abkürzung (downsample)
                    w, b = next(it)
                    assert w.shape[2] == 1
                    put(f, f"l{s}.0d.w", w); put(f, f"l{s}.0d.b", b, True)
                    it = iter([zwei] + list(it))
        for s in range(5):
            for c in range(2):
                w, b = next(it)
                put(f, f"d{s}.{c}.w", w); put(f, f"d{s}.{c}.b", b, True)
        w, b = next(it)
        assert w.shape == (6, 16, 3, 3)
        put(f, "kopf.w", w); put(f, "kopf.b", b, True)


def encoder(src, dst):
    g = onnx.load(src).graph
    init = {i.name: numpy_helper.to_array(i) for i in g.initializer}
    seq = []  # Gewichte in Rechenreihenfolge
    for n in g.node:
        ws = [init[i] for i in n.input if i in init and init[i].size > 1]
        if ws and n.op_type in ("Conv", "LayerNormalization", "MatMul", "Add", "Mul"):
            seq.append((n.op_type, ws))
    it = iter(seq)

    def nimm(op, *formen):
        t, ws = next(it)
        assert t == op and [w.shape for w in ws] == list(formen), (t, [w.shape for w in ws], op, formen)
        return ws

    ch, cnt = (96, 192, 384), (3, 3, 9)
    with open(dst, "wb") as f:
        f.write(b"NTZ1enc\0")
        w, b = nimm("Conv", (96, 1, 4, 4), (96,))
        put(f, "stem.w", w); put(f, "stem.b", b, True)
        w, b = nimm("LayerNormalization", (96,), (96,))
        put(f, "stem.g", w, True); put(f, "stem.h", b, True)
        k = 0
        for s, c in enumerate(ch):
            if s:
                p = ch[s - 1]
                w, b = nimm("LayerNormalization", (p,), (p,))
                put(f, f"ds{s}.g", w, True); put(f, f"ds{s}.h", b, True)
                w, b = nimm("Conv", (c, p, 2, 2), (c,))
                put(f, f"ds{s}.w", w); put(f, f"ds{s}.b", b, True)
            for _ in range(cnt[s]):
                w, b = nimm("Conv", (c, 1, 7, 7), (c,))
                put(f, f"b{k}.dw", w); put(f, f"b{k}.db", b, True)
                w, b = nimm("LayerNormalization", (c,), (c,))
                put(f, f"b{k}.g", w, True); put(f, f"b{k}.h", b, True)
                put(f, f"b{k}.f1", nimm("MatMul", (c, 4 * c))[0]); put(f, f"b{k}.b1", nimm("Add", (4 * c,))[0], True)
                put(f, f"b{k}.f2", nimm("MatMul", (4 * c, c))[0]); put(f, f"b{k}.b2", nimm("Add", (c,))[0], True)
                put(f, f"b{k}.ga", nimm("Mul", (1, c, 1, 1))[0], True)
                k += 1
        put(f, "proj.w", nimm("MatMul", (384, 512))[0]); put(f, "proj.b", nimm("Add", (512,))[0], True)
        put(f, "pos", nimm("Add", (1, 16, 80, 512))[0], True)
        assert next(it, None) is None


def decoder(step, full, dst):
    """Schritt-Decoder (tools/make_decoder_step.py) samt den Matrizen für Schlüssel/Werte des Bilds aus dem vollen Decoder."""
    g = onnx.load(step).graph
    init = {i.name: numpy_helper.to_array(i) for i in g.initializer}
    voll = onnx.load(full).graph
    vinit = {i.name: numpy_helper.to_array(i) for i in voll.initializer}

    def matrix(f, name, n, ini, knoten):
        w = ini[n.input[1]]
        assert w.dtype == np.int8 and not ini[n.input[3]].any()
        cast = next(m for m in knoten if m.op_type == "Cast" and m.input[0] == n.output[0])
        mul = next(m for m in knoten if m.op_type == "Mul" and cast.output[0] in m.input)
        sk = next(m for m in knoten if m.op_type == "Mul" and m.output[0] in mul.input)
        s = [ini[i] for i in sk.input if i in ini]
        assert len(s) == 1 and s[0].size == 1
        put(f, name + ".s", s[0], True)
        put8(f, name + ".w", w)
        add = [m for m in knoten if m.op_type == "Add" and mul.output[0] in m.input]
        if add:
            b = [ini[i] for i in add[0].input if i in ini]
            assert len(b) == 1 and b[0].shape == (w.shape[1],)
            put(f, name + ".b", b[0], True)
        return w.shape, bool(add)

    with open(dst, "wb") as f:
        f.write(b"NTZ1dec\0")
        for i, nm in enumerate(("rhythm", "pitch", "lift", "articulation", "slur", "pos")):
            q = f"model.{nm}_emb.emb.weight_"
            w = (init[q + "quantized"].astype(np.float32) - np.float32(init[q + "zero_point"])) * np.float32(init[q + "scale"])
            if nm == "pos":
                w = w * np.float32(next(init[i] for n in g.node if n.op_type == "Mul" and "pos_emb" in n.output[0] for i in n.input if i in init))
            put(f, f"emb{i}", w, True)
        ln = [n for n in g.node if n.op_type == "LayerNormalization"]
        put(f, "norm.g", init[ln[0].input[1]], True)
        put(f, "norm.b", init[ln[0].input[2]], True)
        # alle übrigen Normierungen haben Einheitsgewichte; ihnen folgt ein gelernter Faktor
        for n in g.node:
            if n.op_type == "SkipLayerNormalization" or n is ln[1]:
                a, b = (init[i] for i in n.input[-2:])
                assert (a == 1).all() and (b == 0).all()
        faktor = [init[n.input[1]] for n in g.node if n.op_type == "Mul" and n.input[1] in init and init[n.input[1]].shape == (512,)]
        assert len(faktor) == 25
        mm = [n for n in g.node if n.op_type == "MatMulInteger"]
        koepfe = mm[-6:]
        mm = iter(mm[:-6])
        for k in range(8):
            for i in range(3):
                put(f, f"s{k}.g{i}", faktor[3 * k + i], True)
            for nm, form, bias in (("qkv", (512, 1536), False), ("sa", (512, 1024), False), ("q", (512, 512), False), ("k", None, False),
                                   ("v", None, False), ("ca", (512, 1024), False), ("f1", (512, 4096), True), ("f2", (2048, 512), True)):
                if form is None:
                    n = next(n for n in voll.node if n.op_type == "MatMulInteger" and f"layers.{3 * k + 1}.1/to_{nm}/" in n.output[0])
                    assert matrix(f, f"s{k}.{nm}", n, vinit, voll.node) == ((512, 512), False)
                else:
                    assert matrix(f, f"s{k}.{nm}", next(mm), init, g.node) == (form, bias)
        assert next(mm, None) is None
        put(f, "ende.g", faktor[24], True)
        gr = {n: k for k, n in enumerate((285, 72, 7, 5, 96, 17))}
        for n in sorted(koepfe, key=lambda n: gr[init[n.input[1]].shape[1]]):
            assert matrix(f, f"kopf{gr[init[n.input[1]].shape[1]]}", n, init, g.node)[1]
        for k, nm in enumerate(("/model/Constant_16_output_0", "/model/Constant_17_output_0")):
            assert init[nm].shape == (16, 80)
            put(f, f"tafel{k}", init[nm], True)


def klein(src, dst):
    """staff_relations / staff_pieces: ordnen benachbarte Notenzeilen einander zu"""
    g = onnx.load(src).graph
    init = {i.name: numpy_helper.to_array(i) for i in g.initializer}
    conv = [[init[i] for i in n.input[1:]] for n in g.node if n.op_type == "Conv"]
    voll = [[init[i] for i in n.input[1:]] for n in g.node if n.op_type == "Gemm"]
    assert [w.shape[0] for w, _ in conv] == [24, 24, 48, 48, 64, 64, 96, 96, 32] and len(voll) == 2 and voll[0][0].shape[0] == 128
    with open(dst, "wb") as f:
        f.write(b"NTZ1kln\0")
        put(f, "form", [voll[0][0].shape[1], voll[1][0].shape[0]], True)
        for i, (w, b) in enumerate(conv):
            put(f, f"c{i}.w", w, True); put(f, f"c{i}.b", b, True)
        for i, (w, b) in enumerate(voll):
            put(f, f"g{i}.w", w, True); put(f, f"g{i}.b", b, True)


if __name__ == "__main__":
    ein, aus = sys.argv[1:3]
    for src in glob.glob(os.path.join(ein, "staff_*.onnx")):
        dst = os.path.join(aus, os.path.basename(src).replace(".onnx", ".netz"))
        klein(src, dst)
        print(dst, os.path.getsize(dst) // 1024, "KB")
    for name, fn in (("segnet_", segnet), ("encoder_", encoder)):
        src = glob.glob(os.path.join(ein, name + "*.onnx"))[0]
        ver = os.path.basename(src)[len(name):-5].replace("pytorch_model_", "")
        dst = os.path.join(aus, f"{name}{ver}.netz")
        fn(src, dst)
        print(dst, os.path.getsize(dst) // 1024, "KB")
    src = glob.glob(os.path.join(ein, "decoderstep_*.onnx"))[0]
    dst = os.path.join(aus, os.path.basename(src).replace("decoderstep_", "decoder_").replace(".onnx", ".netz"))
    decoder(src, glob.glob(os.path.join(ein, "decoder_pytorch_*.onnx"))[0], dst)
    print(dst, os.path.getsize(dst) // 1024, "KB")
