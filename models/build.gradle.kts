// Erkennungsmodelle (~110 MB, Format des eigenen Rechenkerns, siehe tools/make_netz.py) als Install-time-Asset-Pack: Google Play erlaubt für das Basismodul
// höchstens 200 MB. Install-time-Packs kommen mit der Installation und liegen ganz normal im AssetManager
// (assets.openFd("models/…")). Für Debug-APKs bindet app/build.gradle.kts denselben Ordner direkt ein.
plugins {
    alias(libs.plugins.android.asset.pack)
}

assetPack {
    packName.set("models")
    dynamicDelivery {
        deliveryType.set("install-time")
    }
}
