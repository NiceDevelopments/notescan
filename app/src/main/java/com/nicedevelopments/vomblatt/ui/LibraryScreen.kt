package com.nicedevelopments.vomblatt.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nicedevelopments.vomblatt.data.PieceInfo
import com.nicedevelopments.vomblatt.ui.theme.LocalInk
import com.nicedevelopments.vomblatt.ui.theme.Type
import com.nicedevelopments.vomblatt.ui.theme.capped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.nicedevelopments.vomblatt.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.outlined.WorkspacePremium

@Composable
fun LibraryScreen(
    pieces: List<PieceInfo>,
    onOpen: (PieceInfo) -> Unit,
    onDelete: (List<PieceInfo>) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onImportXml: () -> Unit,
    onImportPdf: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onLicenses: () -> Unit,
    isPro: Boolean,
    onPro: () -> Unit,
    dark: Boolean,
    onDark: (Boolean) -> Unit,
) {
    val ink = LocalInk.current
    var menu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    // Auswahlmodus (Stück gedrückt halten): IDs der angekreuzten Stücke, null = aus
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val sel = selection
    // Suche ab einer Handvoll Stücke; Groß-/Kleinschreibung und Akzente spielen keine Rolle
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val searchable = pieces.size >= 6
    val found = remember(pieces, query, searchable) {
        val q = plain(query.trim())
        if (!searchable || q.isEmpty()) pieces else pieces.filter { q in plain(it.title) }
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.activity.compose.BackHandler(sel == null && searchable && query.isNotEmpty()) { query = ""; focus.clearFocus() }
    androidx.activity.compose.BackHandler(sel != null) { selection = null }
    // Kleines Handy quer: Kopf und Fuß niedriger, sonst bliebe für die Stücke kein Platz
    val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 420
    Box(Modifier.fillMaxSize().background(ink.bg).clearSides()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        ) {
            item {
                if (sel != null) Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(top = if (low) 4.dp else 28.dp, bottom = 6.dp).height(if (low) 60.dp else 80.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconAction(Icons.Outlined.Close, stringResource(R.string.cancel), { selection = null }, Modifier.offset(x = (-12).dp))
                    Text(
                        pluralStringResource(R.plurals.selected_count, sel.size, sel.size),
                        style = Type.title, color = ink.ink, modifier = Modifier.weight(1f),
                    )
                    TextButton({ selection = sel + found.map { it.id } }, enabled = found.any { it.id !in sel }) {
                        Text(stringResource(R.string.select_all), style = Type.label)
                    }
                } else Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(top = if (low) 12.dp else 28.dp, bottom = if (low) 0.dp else 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    // Logo-Ränder oben/links ausgleichen, damit die Schrift bündig mit den Karten steht. Keine Stückzahl darunter (Gideon 01.01.2027)
                    Box(Modifier.weight(1f)) { NoteScanLogo(if (low) 44.dp else 62.dp, Modifier.offset(x = (-2).dp, y = (-8).dp)) }
                    Box {
                        IconAction(Icons.Outlined.MoreVert, stringResource(R.string.more_actions), { menu = true })
                        DropdownMenu(menu, { menu = false }, shadowElevation = MENU_RISE) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_open_pdf), style = Type.body) },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                                onClick = { menu = false; onImportPdf() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_open_musicxml), style = Type.body) },
                                leadingIcon = { Icon(Icons.Outlined.Description, null) },
                                onClick = { menu = false; onImportXml() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings), style = Type.body) },
                                leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                                onClick = { menu = false; settings = true },
                            )
                            // Nach dem Kauf steht Pro nur noch in den Einstellungen
                            if (!isPro) DropdownMenuItem(
                                text = { Text(stringResource(R.string.pro_title), style = Type.body) },
                                leadingIcon = { Icon(Icons.Outlined.WorkspacePremium, null) },
                                onClick = { menu = false; onPro() },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (low) 8.dp else 20.dp))
            }
            if (searchable && sel == null) item(key = "search") { SearchField(query, { query = it }) { focus.clearFocus() } }
            if (pieces.isEmpty()) item { EmptyState() }
            else if (found.isEmpty()) item { Text(stringResource(R.string.no_results), style = Type.body, color = ink.ink2, modifier = Modifier.padding(top = 24.dp)) }
            items(found, key = { it.id }) { p ->
                PieceRow(
                    p, Modifier.animateItem(fadeInSpec = tween(180), placementSpec = tween(240), fadeOutSpec = tween(120)), selecting = sel != null, checked = sel?.contains(p.id) == true,
                    onClick = {
                        if (sel == null) onOpen(p)
                        else selection = (if (p.id in sel) sel - p.id else sel + p.id).takeIf { it.isNotEmpty() }
                    },
                    onLongClick = { selection = (sel ?: emptySet()) + p.id },
                )
            }
        }

        // Beim Rollen laufen die Stücke nicht durch Uhrzeit und Akkuanzeige
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(ink.bg.copy(alpha = 0.92f)).windowInsetsTopHeight(WindowInsets.statusBars))

        // Aktionen unten, mit dem Daumen erreichbar
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fadeAbove(ink.bg)
                .background(ink.bg)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = if (low) 6.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sel != null) {
                PrimaryButton(stringResource(R.string.delete), Icons.Outlined.Delete, { confirmDelete = true }, Modifier.weight(1f), enabled = sel.isNotEmpty())
            } else {
                PrimaryButton(stringResource(R.string.take_photo), Icons.Outlined.CameraAlt, onCamera, Modifier.weight(1f))
                IconAction(Icons.Outlined.Image, stringResource(R.string.pick_gallery), onGallery, size = 56.dp, filled = true)
            }
        }
    }
    if (confirmDelete && sel != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(pluralStringResource(R.plurals.delete_many_title, sel.size, sel.size), style = Type.item) },
            text = { Text(stringResource(R.string.delete_body), style = Type.body) },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    onDelete(pieces.filter { it.id in sel })
                    selection = null
                }) { Text(stringResource(R.string.delete), color = ink.warn) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.keep)) } },
        )
    }
    if (settings) SettingsDialog(
        dark, onDark,
        onPro = if (isPro) ({ settings = false; onPro() }) else null,
        onBackup = if (pieces.isNotEmpty()) ({ settings = false; onBackup() }) else null,
        onRestore = { settings = false; onRestore() },
        onLicenses = { settings = false; onLicenses() },
        onClose = { settings = false },
    )
}

/** Für die Suche: klein geschrieben, ohne Akzente. */
private fun plain(t: String): String =
    java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, onDone: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).lifted(RoundedCornerShape(24.dp), 2.dp).clip(RoundedCornerShape(24.dp)).background(ink.surface).heightIn(min = 48.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = ink.ink2, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        val hint = stringResource(R.string.search)
        androidx.compose.foundation.text.BasicTextField(
            query, onQuery, Modifier.weight(1f).padding(vertical = 12.dp).semantics { contentDescription = hint },
            singleLine = true, textStyle = Type.body.copy(color = ink.ink), cursorBrush = androidx.compose.ui.graphics.SolidColor(ink.accent),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onDone() }),
            decorationBox = { field -> Box { if (query.isEmpty()) Text(hint, style = Type.body, color = ink.ink3); field() } },
        )
        if (query.isNotEmpty()) IconAction(Icons.Outlined.Close, stringResource(R.string.cancel), { onQuery("") }) else Spacer(Modifier.width(16.dp))
    }
}

@Composable
private fun EmptyState() {
    val ink = LocalInk.current
    Column(Modifier.fillMaxWidth().padding(top = 40.dp, end = 24.dp)) {
        Text(stringResource(R.string.empty_title), style = Type.title, color = ink.ink)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.empty_body),
            style = Type.body, color = ink.ink2,
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PieceRow(p: PieceInfo, modifier: Modifier, selecting: Boolean, checked: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ink = LocalInk.current
    val thumb by produceState<ImageBitmap?>(null, p.id) {
        value = withContext(Dispatchers.IO) {
            if (p.thumb.exists()) BitmapFactory.decodeFile(p.thumb.absolutePath)?.asImageBitmap() else null
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .lifted(RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(if (checked) ink.raised else ink.surface)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onLongClick() },
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(
                checked, null, Modifier.padding(end = 10.dp),
                colors = CheckboxDefaults.colors(checkedColor = ink.accent, uncheckedColor = ink.ink2, checkmarkColor = ink.bg),
            )
        }
        Box(
            Modifier.size(width = 56.dp, height = 72.dp).lifted(RoundedCornerShape(10.dp), 2.dp).clip(RoundedCornerShape(10.dp)).background(ink.raised),
            contentAlignment = Alignment.Center,
        ) {
            thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                ?: Icon(Icons.Outlined.Description, null, tint = ink.ink3)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = Type.item, color = ink.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text((MusicNames.keyOfStored(p.key)?.let { (f, minor) -> keyLabel(f, minor) } ?: p.key).let { if (it.isBlank()) "" else "$it · " } + "${p.time} · " + pluralStringResource(R.plurals.measures, p.measures, p.measures), style = Type.label, color = ink.ink2)
        }
    }
}

@Composable
internal fun SettingsSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body.capped(1.2f), color = ink.ink, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            on, null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ink.ink, checkedThumbColor = ink.bg, checkedBorderColor = ink.ink,
                uncheckedTrackColor = ink.bg, uncheckedThumbColor = ink.ink2, uncheckedBorderColor = ink.ink2,
            ),
        )
    }
}

/** „Mehr von Nice Developments“: je App Name, eine sachliche Zeile, Tippen öffnet die Play-Seite (keine Bilder, keine Werbung). */
@Composable
internal fun MoreAppsDialog(onClose: () -> Unit) {
    val ink = LocalInk.current
    val context = androidx.compose.ui.platform.LocalContext.current
    class App(val name: String, val desc: Int, val icon: Int, val pkg: String)
    val apps = listOf(
        App("HarmoniChords", R.string.app_harmonichords_desc, R.drawable.app_harmonichords, "com.nicedevelopments.harmonichords"),
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.more_apps), style = Type.item) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for (app in apps) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(ink.raised)
                            .clickable(role = Role.Button) { PlayReview.openStore(context, app.pkg) }
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(androidx.compose.ui.res.painterResource(app.icon), null, Modifier.size(64.dp).clip(RoundedCornerShape(15.dp)))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(app.name, style = Type.item, color = ink.ink)
                                Text(stringResource(app.desc), style = Type.label, color = ink.ink2, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        // sieht aus wie ein Knopf, damit man das Antippen erkennt; getippt wird die ganze Karte
                        Box(
                            Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ink.accent).padding(vertical = 10.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(stringResource(R.string.see_in_store), style = Type.button.copy(fontSize = Type.body.fontSize), color = ink.onAccent) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text(stringResource(R.string.done)) } },
    )
}
