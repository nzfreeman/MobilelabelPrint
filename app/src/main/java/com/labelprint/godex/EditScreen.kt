package com.labelprint.godex

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import androidx.compose.material3.Slider

/**
 * 라벨 설정 화면. 사진 없이 모두 숫자로 정한다.
 * ① 라벨(종이) 크기 ② 인쇄 영역 개수 ③ 영역마다 위치·크기(mm, 라벨 왼쪽 위 기준)와 들어갈 내용.
 */
@Composable
internal fun EditScreen(
    template: LabelTemplate, settings: PrinterSettings, store: Store, others: List<LabelTemplate>,
    phrases: List<Phrase>,
    onSave: (LabelTemplate) -> Unit, onBack: () -> Unit,
) {
    var t by remember(template.id) {
        mutableStateOf(if (template.areas.isEmpty()) template.copy(areas = listOf(Ezpl.newArea(template))) else template)
    }
    val (designW, designH) = Ezpl.designSize(t)

    fun setArea(i: Int, change: (PrintArea) -> PrintArea) {
        t = t.copy(areas = t.areas.mapIndexed { n, a -> if (n == i) change(a) else a })
    }

    var photoNote by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // 다른 라벨 설정을 가져오면 숫자 칸을 새 값으로 다시 그리기 위한 번호
    var rev by remember { mutableStateOf(0) }
    var showCopy by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }

    fun autoCrop(path: String) {
        scope.launch {
            val found = withContext(Dispatchers.IO) { Imaging.detectLabel(path) }
            if (t.imagePath == path) {
                t = t.copy(outline = found)
                photoNote = if (found == NRect.FULL) "라벨을 자동으로 찾지 못했습니다. '직접 자르기'로 맞추세요." else ""
            }
        }
    }

    val picker = rememberPhotoPicker(store) { path ->
        if (path == null) photoNote = "사진을 읽지 못했습니다." else {
            t = t.copy(imagePath = path, outline = NRect.FULL); photoNote = ""; cropping = false
            autoCrop(path)
        }
    }
    // ── 인쇄 영역에 넣을 그림 파일(PDF·PNG·JPG) ──
    var pickFor by remember { mutableStateOf(-1) }
    var fileNote by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var pdfChoice by remember { mutableStateOf<PdfChoice?>(null) }

    fun importInto(i: Int, f: PickedFile, page: Int, pages: Int) {
        importing = true
        fileNote = "파일을 가져오는 중…"
        scope.launch {
            val dest = File(store.areaImageDir, "${UUID.randomUUID()}.png")
            val err = withContext(Dispatchers.IO) {
                val e = if (f.kind == ImageFit.KIND_PDF) Imaging.importPdfPage(f.file, page, dest) else Imaging.importImage(f.file, dest)
                f.file.delete()
                e
            }
            importing = false
            if (err != null) fileNote = err else {
                val name = if (pages > 1) "${f.name} (${page + 1}쪽)" else f.name
                setArea(i) { it.copy(image = true, imagePath = dest.path, imageName = name) }
                fileNote = ""
            }
        }
    }

    val pickFile = rememberFilePicker { f ->
        val i = pickFor
        when {
            f == null || i !in t.areas.indices -> fileNote = "파일을 읽지 못했습니다."
            f.kind == ImageFit.KIND_OTHER -> { fileNote = "PDF, PNG, JPG 파일만 쓸 수 있습니다."; f.file.delete() }
            f.kind == ImageFit.KIND_PDF -> scope.launch {
                val n = withContext(Dispatchers.IO) { Imaging.pdfPageCount(f.file) }
                when {
                    n <= 0 -> { fileNote = "PDF를 열지 못했습니다. 암호가 걸렸거나 손상된 파일일 수 있습니다."; f.file.delete() }
                    n == 1 -> importInto(i, f, 0, 1)
                    else -> pdfChoice = PdfChoice(i, f, n)
                }
            }
            else -> importInto(i, f, 0, 1)
        }
    }

    val fullPhoto = rememberBitmap(t.imagePath, 1200)
    val photo = remember(fullPhoto, t.outline) { fullPhoto?.let { Imaging.crop(it, t.outline) } }

    var preview by remember { mutableStateOf<Imaging.LabelPreview?>(null) }
    LaunchedEffect(t, phrases, settings.dpi) {
        // 미리보기에서는 문구 항목을 고른 문구(없으면 첫 문구, 그것도 없으면 항목 이름)로 채운다.
        val sample = t.copy(picks = phrases.associate { p ->
            p.key to (t.picks[p.key]?.takeIf { it.isNotBlank() } ?: p.options.firstOrNull() ?: p.title)
        })
        preview = withContext(Dispatchers.Default) {
            Imaging.previewLabel(sample, "QB0000", "01/01/2026", "01/01/2030", settings.dpi)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Header("라벨 설정", onBack = onBack)
        OutlinedTextField(
            value = t.name, onValueChange = { t = t.copy(name = it) },
            label = { Text("라벨 이름") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )

        if (others.isNotEmpty()) {
            OutlinedButton(onClick = { showCopy = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("기존 라벨 설정 가져오기")
            }
            Text(
                "이미 등록한 라벨의 크기, 인쇄 영역, 내용, 글자 설정을 그대로 가져옵니다. 이름과 사진은 바뀌지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Section("라벨 사진 (라벨을 알아보는 용도)")
        if (cropping && fullPhoto != null) {
            CropEditor(fullPhoto, t.outline) { t = t.copy(outline = it) }
            Text("파란 사각형을 라벨 가장자리에 맞추세요. 모서리나 변을 끌어서 조정합니다.", style = MaterialTheme.typography.bodySmall)
        } else if (photo != null) {
            Image(
                photo.asImageBitmap(), contentDescription = "라벨 사진",
                modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp), contentScale = ContentScale.Fit,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = picker.camera) { Text(if (t.imagePath.isBlank()) "사진 찍기" else "다시 찍기") }
            OutlinedButton(onClick = picker.gallery) { Text("갤러리에서") }
            if (t.imagePath.isNotBlank()) {
                OutlinedButton(onClick = { t = t.copy(imagePath = "", outline = NRect.FULL); cropping = false }) { Text("사진 빼기") }
            }
        }
        if (t.imagePath.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { cropping = false; autoCrop(t.imagePath) }) { Text("라벨만 자동 자르기") }
                OutlinedButton(onClick = { cropping = !cropping }) { Text(if (cropping) "자르기 완료" else "직접 자르기") }
            }
        }
        if (photoNote.isNotBlank()) Text(photoNote, color = MaterialTheme.colorScheme.error)
        Text(
            "사진은 인쇄 위치 계산에 쓰지 않습니다. 크기와 인쇄 영역은 아래에 입력한 숫자대로 저장됩니다.",
            style = MaterialTheme.typography.bodySmall,
        )

        key(rev) {
        // ───── ① 라벨 크기 ─────
        Section("① 라벨(종이) 크기")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumField("가로 mm", mm(designW), Modifier.weight(1f), decimal = true) { s ->
                s.toFloatOrNull()?.let { v -> if (v > 0) t = Ezpl.withDesignSize(t, v, Ezpl.designSize(t).second) }
            }
            NumField("세로 mm", mm(designH), Modifier.weight(1f), decimal = true) { s ->
                s.toFloatOrNull()?.let { v -> if (v > 0) t = Ezpl.withDesignSize(t, Ezpl.designSize(t).first, v) }
            }
            NumField("라벨 간격 mm", fmt(t.gapMm), Modifier.weight(1f), decimal = true) { s ->
                s.toFloatOrNull()?.let { if (it >= 0) t = t.copy(gapMm = it) }
            }
        }
        Text(
            "라벨 한 장을 글자가 바로 보이게 놓았을 때의 실제 크기를 자로 재서 넣으세요. 간격은 라벨과 라벨 사이의 빈 띠입니다.",
            style = MaterialTheme.typography.bodySmall,
        )
        Text("라벨 글자가 똑바로 보이게 놓았을 때, 프린터에서 먼저 나오는 변", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        Chips(listOf(0 to "위쪽", 90 to "왼쪽", 180 to "아래쪽", 270 to "오른쪽"), t.rotation) { r ->
            val (w, h) = Ezpl.designSize(t)
            t = Ezpl.withDesignSize(t, w, h, r)
        }
        Check("거꾸로 인쇄 (업사이드 다운)", t.upsideDown) { v -> t = t.copy(upsideDown = v) }
        Text(
            "프린터로 보내는 값: 폭 ${mm(t.widthMm)} mm × 길이(용지 진행 방향) ${mm(t.lengthMm)} mm, 간격 ${mm(t.gapMm)} mm. " +
                "이 길이가 실제 라벨과 다르면 프린터가 라벨을 찾지 못해 인쇄 도중 멈춥니다.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (t.widthMm > 60f) {
            Text(
                "프린터 기준 폭이 ${mm(t.widthMm)} mm입니다. EZ2350i는 폭 60 mm까지만 넣을 수 있습니다. " +
                    "가로·세로 값이나 '먼저 나오는 쪽'을 다시 확인하세요.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
            )
        }

        // ───── ② 인쇄 영역 ─────
        Section("② 인쇄 영역 개수")
        Chips((1..MAX_AREAS).map { it to "${it}개" }, t.areas.size) { n ->
            var list = t.areas.take(n)
            while (list.size < n) list = list + Ezpl.newArea(t.copy(areas = list))
            t = t.copy(areas = list)
        }

        t.areas.forEachIndexed { i, a ->
            key(i) {
                Section("인쇄 영역 ${i + 1}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("왼쪽에서 mm", mm(a.xMm), Modifier.weight(1f), decimal = true) { s ->
                        s.toFloatOrNull()?.let { v -> setArea(i) { it.copy(xMm = v) } }
                    }
                    NumField("위에서 mm", mm(a.yMm), Modifier.weight(1f), decimal = true) { s ->
                        s.toFloatOrNull()?.let { v -> setArea(i) { it.copy(yMm = v) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("영역 가로 mm", mm(a.wMm), Modifier.weight(1f), decimal = true) { s ->
                        s.toFloatOrNull()?.let { v -> setArea(i) { it.copy(wMm = v) } }
                    }
                    NumField("영역 세로 mm", mm(a.hMm), Modifier.weight(1f), decimal = true) { s ->
                        s.toFloatOrNull()?.let { v -> setArea(i) { it.copy(hMm = v) } }
                    }
                }
                Ezpl.areaProblem(t, a)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text("이 영역에 찍을 것", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Chips(listOf(false to "글자", true to "그림 (PDF·PNG·JPG)"), a.image) { v -> setArea(i) { it.copy(image = v) } }
                if (a.image) {
                    ImageAreaSettings(
                        a, preview?.areas?.getOrNull(i), importing, if (pickFor == i) fileNote else "",
                        onPick = { pickFor = i; fileNote = ""; pickFile() },
                        onChange = { change -> setArea(i, change) },
                        onFullLabel = {
                            setArea(i) { Ezpl.fullLabelArea(it, t) }; rev++
                        },
                        onFitAspect = { aspect ->
                            setArea(i) { Ezpl.fitAreaToAspect(it, aspect, designW, designH) }; rev++
                        },
                    )
                } else {
                    OutlinedTextField(
                        value = a.text, onValueChange = { v -> setArea(i) { it.copy(text = v) } },
                        label = { Text("이 영역에 인쇄할 내용 (줄마다 한 줄)") }, minLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text("눌러서 내용에 항목 추가", style = MaterialTheme.typography.bodySmall)
                    Chips(
                        listOf("{BATCH}" to "+배치번호", "{BB}" to "+Best Before", "{MFG}" to "+MFG Date") +
                            phrases.map { "{${it.key}}" to "+${it.title}" } + (FULL_LABEL_TEXT to "무지 라벨 전체 항목"),
                        "",
                    ) { add ->
                        setArea(i) {
                            if (add == FULL_LABEL_TEXT || it.text.isBlank()) it.copy(text = add)
                            else it.copy(text = it.text.trimEnd('\n') + "\n" + add)
                        }
                    }
                    NumField("글자 크기 pt (0 = 영역에 꽉 차게)", fmt(a.fontPt), Modifier.fillMaxWidth(), decimal = true) { s ->
                        s.toFloatOrNull()?.let { v -> if (v >= 0) setArea(i) { it.copy(fontPt = v) } }
                    }
                    Check("굵은 글씨 (Bold)", a.bold) { v -> setArea(i) { it.copy(bold = v) } }
                    Check("가운데 정렬", a.centered) { v -> setArea(i) { it.copy(centered = v) } }
                    preview?.areas?.getOrNull(i)?.let { r ->
                        if (!r.fits) {
                            Text(
                                "가장 작은 글씨로도 이 영역에 들어가지 않습니다. 영역을 키우거나 내용을 줄이세요.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                            )
                        } else if (a.fontPt > 0f && r.pt < a.fontPt - 0.3f) {
                            Text(
                                "${fmt(a.fontPt)} pt는 이 영역보다 커서 ${mm(r.pt)} pt로 줄여 인쇄합니다. 그 크기로 찍으려면 영역을 키우세요.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            Text("인쇄될 글자 크기 ${mm(r.pt)} pt", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        }
        Text(
            "내용 안의 {BATCH}, {MFG}, {BB} 자리에는 인쇄 화면에서 입력한 배치번호, MFG Date, Best Before가 들어갑니다. " +
                "\"Batch:\", \"Best Before:\", \"MFG:\" 같은 머리말은 여기에 적지 말고 인쇄 화면의 '머리말'에서 켜고 끄세요. " +
                "MFG Date를 비우면 {MFG}가 있는 줄은 인쇄하지 않습니다. 고정 문구만 넣어도 됩니다. " +
                "제품명·무게·수량·보관방법·RMP 번호·원산지·회사명은 미리 써 둔 문구 중에서 인쇄 화면에서 고르고, '인쇄 안 함'을 고르면 그 줄은 빠집니다.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
        )

        Section("미리보기 (${mm(designW)} × ${mm(designH)} mm)")
        preview?.let {
            Image(
                it.bmp.asImageBitmap(), contentDescription = "라벨 미리보기",
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp), contentScale = ContentScale.Fit,
            )
        }
        Text("빨간 사각형이 인쇄 영역입니다. 예시 값으로 채워서 보여 줍니다.", style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(16.dp))
        val problem = t.areas.indices.firstOrNull { Ezpl.areaProblem(t, t.areas[it]) != null }
        val noImage = Ezpl.missingImage(t)
        Button(
            enabled = problem == null && noImage == null && !importing,
            onClick = {
                // 사진을 바꿨거나 뺐으면 예전 사진 파일은 지운다.
                if (template.imagePath.isNotBlank() && template.imagePath != t.imagePath) File(template.imagePath).delete()
                onSave(t.copy(configured = true))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("저장하고 인쇄 화면으로") }
        if (problem != null) {
            Text("인쇄 영역 ${problem + 1}의 위치·크기를 먼저 고치세요.", color = MaterialTheme.colorScheme.error)
        } else if (noImage != null) {
            Text("인쇄 영역 ${noImage + 1}에 넣을 그림 파일을 고르세요.", color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
    }

    pdfChoice?.let { c ->
        AlertDialog(
            onDismissRequest = { c.file.file.delete(); pdfChoice = null },
            title = { Text("인쇄할 쪽 선택 (전체 ${c.pages}쪽)") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(c.file.name, style = MaterialTheme.typography.bodySmall)
                    Chips((0 until c.pages).map { it to "${it + 1}쪽" }, -1) { page ->
                        pdfChoice = null
                        importInto(c.area, c.file, page, c.pages)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { c.file.file.delete(); pdfChoice = null }) { Text("취소") } },
        )
    }

    if (showCopy) {
        AlertDialog(
            onDismissRequest = { showCopy = false },
            title = { Text("설정을 가져올 라벨") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    others.forEach { src ->
                        val (w, h) = Ezpl.designSize(src)
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                t = Ezpl.copySettings(t, src); rev++; showCopy = false
                            }.padding(vertical = 10.dp),
                        ) {
                            Text(src.name)
                            Text(
                                "${mm(w)} × ${mm(h)} mm · 인쇄 영역 ${src.areas.size}개",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showCopy = false }) { Text("취소") } },
        )
    }
}

/** 여러 쪽 PDF를 골랐을 때 어느 쪽을 쓸지 묻기 위한 값. */
internal class PdfChoice(val area: Int, val file: PickedFile, val pages: Int)

/** 그림 영역 설정: 파일 고르기, 맞춤 방식, 흑백 변환, 영역 크기 맞추기. */
@Composable
private fun ImageAreaSettings(
    a: PrintArea, rendered: Imaging.Rendered?, importing: Boolean, note: String,
    onPick: () -> Unit, onChange: ((PrintArea) -> PrintArea) -> Unit,
    onFullLabel: () -> Unit, onFitAspect: (Float) -> Unit,
) {
    OutlinedButton(onClick = onPick, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
        Text(if (a.imagePath.isBlank()) "파일 고르기 (PDF·PNG·JPG)" else "다른 파일로 바꾸기")
    }
    Text(
        if (a.imagePath.isBlank()) "폰 저장소, 다운로드, 구글 드라이브에서 고를 수 있습니다. PDF는 쪽을 골라 그림으로 바꿉니다."
        else "파일: ${a.imageName.ifBlank { "그림" }}",
        style = MaterialTheme.typography.bodySmall,
    )
    if (note.isNotBlank()) {
        Text(note, color = if (importing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
    }
    if (a.imagePath.isBlank()) return

    rendered?.let { r ->
        Image(
            r.bmp.asImageBitmap(), contentDescription = "이 영역에 찍힐 흑백 그림",
            modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).padding(vertical = 4.dp),
            contentScale = ContentScale.Fit,
        )
    }
    Text("영역에 맞추는 방법", style = MaterialTheme.typography.bodySmall)
    Chips(FIT_MODES, a.imageFit) { v -> onChange { it.copy(imageFit = v) } }
    Check("그림 둘레의 흰 여백 자동으로 잘라 내기", a.trimWhite) { v -> onChange { it.copy(trimWhite = v) } }

    val aspect by produceState<Float?>(null, a.imagePath, a.trimWhite) {
        value = withContext(Dispatchers.IO) { Imaging.imageAspect(a) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onFullLabel) { Text("라벨 전체를 영역으로") }
        OutlinedButton(onClick = { aspect?.let(onFitAspect) }, enabled = aspect != null) { Text("그림 비율로 영역 맞추기") }
    }
    Text(
        "'그림 비율로 영역 맞추기'는 왼쪽 위 위치와 가로를 그대로 두고 세로를 그림 비율에 맞춥니다(라벨 밖으로 나가면 가로를 줄임).",
        style = MaterialTheme.typography.bodySmall,
    )

    Text("흑백 변환", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    Chips(listOf(false to "선명하게 (로고·글자·바코드)", true to "사진 (점으로 명암 표현)"), a.dither) { v ->
        onChange { it.copy(dither = v) }
    }
    Text("진하기 ${a.threshold} (클수록 진하게, 기본 128)", style = MaterialTheme.typography.bodySmall)
    Slider(
        value = a.threshold.toFloat(), valueRange = 40f..230f,
        onValueChange = { v -> onChange { it.copy(threshold = v.toInt()) } },
    )
    Text(
        "프린터는 검정과 흰색만 찍습니다. 위 그림이 실제로 찍힐 모양입니다. 가는 선이 끊기면 진하기를 올리고, 뭉개지면 내리세요.",
        style = MaterialTheme.typography.bodySmall,
    )
}
