package com.kmpgaraj.xprinter_label

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.TypedValue
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.kmpgaraj.xprinter_label.ui.FieldLabel
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmpgaraj.xprinter_label.printer.LabelBitmapRenderer
import com.kmpgaraj.xprinter_label.printer.LabelContent
import com.kmpgaraj.xprinter_label.printer.LabelJob
import com.kmpgaraj.xprinter_label.printer.LabelSize
import com.kmpgaraj.xprinter_label.printer.LabelType
import com.kmpgaraj.xprinter_label.printer.Parcel
import com.kmpgaraj.xprinter_label.printer.Receiver
import com.kmpgaraj.xprinter_label.printer.Sender
import com.kmpgaraj.xprinter_label.printer.PrinterUiState
import com.kmpgaraj.xprinter_label.printer.UsbPrinterInfo
import com.kmpgaraj.xprinter_label.printer.formatLabelDate
import com.kmpgaraj.xprinter_label.ui.AppCard
import com.kmpgaraj.xprinter_label.ui.AppHeader
import com.kmpgaraj.xprinter_label.ui.CardTitle
import com.kmpgaraj.xprinter_label.ui.DateSelectField
import com.kmpgaraj.xprinter_label.ui.ErrorText
import com.kmpgaraj.xprinter_label.ui.GhostButton
import com.kmpgaraj.xprinter_label.ui.LabeledTextField
import com.kmpgaraj.xprinter_label.ui.NoteBox
import com.kmpgaraj.xprinter_label.ui.PrimaryButton
import com.kmpgaraj.xprinter_label.ui.PrinterRow
import com.kmpgaraj.xprinter_label.ui.SegmentedTabs
import com.kmpgaraj.xprinter_label.ui.SelectField
import com.kmpgaraj.xprinter_label.ui.ToggleRow
import com.kmpgaraj.xprinter_label.ui.theme.XPrinterLabelTheme
import com.kmpgaraj.xprinter_label.ui.theme.palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Marks the "Custom size" entry of the size dropdown. */
private const val CUSTOM_SIZE = -1

/** At this width the screen switches from one column to the two-column layout. */
private val WideLayoutMinWidth = 720.dp

private val ContentMaxWidth = 1100.dp

/** The last entry of the size dropdown, after the standard sizes. */
private const val CUSTOM_SIZE_LABEL = "Custom size"

@Composable
fun LabelScreen(
    printerState: PrinterUiState,
    onRefreshPrinters: () -> Unit,
    onSelectPrinter: (String) -> Unit,
    onPrint: (LabelJob) -> Unit,
    onTestPrint: (LabelJob) -> Unit,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
    /** The sender saved last time; the Sender form starts with it. */
    initialSender: Sender = Sender(),
    /** Called with the new sender whenever it is edited or cleared, so it can be saved. */
    onSenderChanged: (Sender) -> Unit = {},
    /** The Expiry record saved last time; the Expiry form starts with it. */
    initialExpiry: LabelContent.Expiry = LabelContent.Expiry(),
    /** Called with the new record on every edit, so the last one is always saved. */
    onExpiryChanged: (LabelContent.Expiry) -> Unit = {},
    /** The logo printed at the top of Address labels: the user's own, or the built-in one. */
    initialLogo: Bitmap? = null,
    /** Whether [initialLogo] is the user's own picture rather than the built-in logo. */
    initialLogoCustom: Boolean = false,
    /** Saves the picture at the Uri as the logo and returns it, or null if it is not a usable image. */
    onLogoPicked: (Uri) -> Bitmap? = { null },
    /** Forgets the user's own logo and returns the built-in one. */
    onLogoReset: () -> Bitmap? = { null }
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(printerState.message) {
        printerState.message?.let {
            // Long, because a printer error message takes a while to read.
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
            onMessageShown()
        }
    }

    var typeIndex by rememberSaveable { mutableStateOf(0) }
    val type = LabelType.entries[typeIndex]
    var expiry by rememberSaveable(stateSaver = ExpirySaver) { mutableStateOf(initialExpiry) }
    // Every edit is saved, so the last record is always there for the next label.
    val updateExpiry: (LabelContent.Expiry) -> Unit = {
        expiry = it
        onExpiryChanged(it)
    }
    var sender by rememberSaveable(stateSaver = SenderSaver) { mutableStateOf(initialSender) }
    var logo by remember { mutableStateOf(initialLogo) }
    var customLogo by remember { mutableStateOf(initialLogoCustom) }
    val scope = rememberCoroutineScope()
    val pickLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            // Reading and shrinking the picture takes a moment, so it is done off the main thread.
            scope.launch(Dispatchers.IO) {
                onLogoPicked(uri)?.let {
                    logo = it
                    customLogo = true
                }
            }
        }
    }
    // True while an Address label is being drawn for printing, so Print is not pressed twice.
    var preparingLabel by remember { mutableStateOf(false) }
    val view = LocalView.current
    var receiver by rememberSaveable(stateSaver = ReceiverSaver) { mutableStateOf(Receiver()) }
    // A new parcel is issued today unless the date is changed.
    var parcel by rememberSaveable(stateSaver = ParcelSaver) { mutableStateOf(Parcel(issuedDate = todayText())) }
    // Index into LabelSize.standard, or CUSTOM_SIZE for the typed-in size below.
    var sizeIndex by rememberSaveable {
        mutableStateOf(LabelSize.standard.indexOf(LabelSize.default))
    }
    var customWidthCm by rememberSaveable { mutableStateOf("4") }
    var customHeightCm by rememberSaveable { mutableStateOf("3") }
    var copies by rememberSaveable { mutableStateOf("1") }
    // Labels side by side across the roll, and the gap between them.
    var columns by rememberSaveable { mutableStateOf("1") }
    var columnGapCm by rememberSaveable { mutableStateOf("0.2") }

    // Sizes too small for this type of label are not offered.
    val allowedSizes = LabelSize.standard.filter { type.allows(it) }
    // A size picked for another label type may not suit this one; fall back to this type's default.
    val standardIndex = sizeIndex.takeIf { it == CUSTOM_SIZE || type.allows(LabelSize.standard[it]) }
        ?: LabelSize.standard.indexOf(type.defaultSize)
    val isCustom = standardIndex == CUSTOM_SIZE
    val customSize: LabelSize? = run {
        val w = LabelSize.cmToMm(customWidthCm)
        val h = LabelSize.cmToMm(customHeightCm)
        if (w != null && h != null) LabelSize(w, h) else null
    }
    val labelSize: LabelSize? = if (isCustom) {
        customSize?.takeIf { type.allows(it) }
    } else {
        LabelSize.standard[standardIndex]
    }
    val copyCount = copies.toIntOrNull()
    val columnCount = columns.toIntOrNull()?.takeIf { it in 1..LabelJob.MAX_COLUMNS }
    val columnGapMm = LabelSize.cmToMm(columnGapCm, 0..LabelJob.MAX_COLUMN_GAP_MM)
    // The gap only matters once there is more than one column.
    val columnsValid = columnCount != null && (columnCount == 1 || columnGapMm != null)
    // Null until there is something to print.
    val content: LabelContent? = when (type) {
        // Every field is optional, but at least one is needed to have anything to print.
        LabelType.EXPIRY ->
            expiry.takeUnless { it.isEmpty }

        // Every field is optional too: an empty one stays blank on the label, to write by hand.
        LabelType.ADDRESS -> LabelContent.Address(sender, receiver, parcel, logo)
    }
    val canPrint = printerState.canPrint && !preparingLabel && content != null &&
        labelSize != null && copyCount != null && copyCount > 0 && columnsValid

    // What the preview shows while an Expiry label has nothing typed in yet.
    val previewContent: LabelContent = content ?: LabelContent.Expiry(
        mrp = "0.00",
        mfd = "dd/mm/yyyy",
        exp = "dd/mm/yyyy",
        batchNo = "B-2041",
        monthYearOnly = expiry.monthYearOnly
    )

    // The diagnostic Test print needs a valid size and column layout, but not filled-in fields.
    val testJob = if (labelSize != null && columnsValid) {
        LabelJob(
            content = previewContent,
            widthMm = labelSize.widthMm,
            heightMm = labelSize.heightMm,
            columns = columnCount,
            columnGapMm = columnGapMm ?: LabelJob.DEFAULT_COLUMN_GAP_MM
        )
    } else null

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.palette.background,
        // The header and the scrolling content apply the system-bar insets themselves.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.navigationBarsPadding()) }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val wide = maxWidth >= WideLayoutMinWidth
            val sidePadding = if (wide) 32.dp else 16.dp

            val typeTabs: @Composable () -> Unit = {
                SegmentedTabs(
                    options = LabelType.entries.map { it.displayName },
                    selectedIndex = typeIndex,
                    onSelect = { typeIndex = it }
                )
            }

            val detailsCard: @Composable () -> Unit = {
                when (type) {
                    // The header (logo and contact number) comes first, as it does on the label.
                    LabelType.ADDRESS -> Column(verticalArrangement = Arrangement.spacedBy(if (wide) 20.dp else 16.dp)) {
                        SenderCard(
                            sender = sender,
                            logo = logo,
                            customLogo = customLogo,
                            onChange = {
                                sender = it
                                onSenderChanged(it)
                            },
                            onClear = {
                                sender = Sender()
                                onSenderChanged(Sender())
                            },
                            onChooseLogo = {
                                pickLogo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onUseDefaultLogo = {
                                logo = onLogoReset()
                                customLogo = false
                            }
                        )
                        ReceiverCard(receiver = receiver, onChange = { receiver = it }, wide = wide)
                        ParcelCard(parcel = parcel, onChange = { parcel = it }, wide = wide)
                    }

                    LabelType.EXPIRY -> AppCard {
                        CardTitle("Label details")
                        // The fields follow the order they are printed in: MRP, MFD, EXP, batch no.
                        val mrpField: @Composable (Modifier) -> Unit = { fieldModifier ->
                            LabeledTextField(
                                label = "MRP",
                                value = expiry.mrp,
                                onValueChange = { updateExpiry(expiry.copy(mrp = it)) },
                                modifier = fieldModifier,
                                placeholder = "e.g. 250.00"
                            )
                        }
                        val mfdField: @Composable (Modifier) -> Unit = { fieldModifier ->
                            DatePickerField(
                                label = "MFD",
                                value = expiry.mfd,
                                monthYearOnly = expiry.monthYearOnly,
                                onDateSelected = { updateExpiry(expiry.copy(mfd = it)) },
                                modifier = fieldModifier
                            )
                        }
                        val expField: @Composable (Modifier) -> Unit = { fieldModifier ->
                            DatePickerField(
                                label = "EXP",
                                value = expiry.exp,
                                monthYearOnly = expiry.monthYearOnly,
                                onDateSelected = { updateExpiry(expiry.copy(exp = it)) },
                                modifier = fieldModifier
                            )
                        }
                        val batchField: @Composable (Modifier) -> Unit = { fieldModifier ->
                            LabeledTextField(
                                label = "Batch no",
                                value = expiry.batchNo,
                                onValueChange = { updateExpiry(expiry.copy(batchNo = it)) },
                                modifier = fieldModifier,
                                placeholder = "e.g. B-2041"
                            )
                        }
                        // Two to a row only when there is room; stacked on a phone.
                        if (wide) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                mrpField(Modifier.weight(1f))
                                mfdField(Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                expField(Modifier.weight(1f))
                                batchField(Modifier.weight(1f))
                            }
                        } else {
                            mrpField(Modifier)
                            mfdField(Modifier)
                            expField(Modifier)
                            batchField(Modifier)
                        }
                        ToggleRow(
                            label = "Hide the day",
                            description = "Print MFD and EXP as month/year only, for example 03/2026.",
                            checked = expiry.monthYearOnly,
                            onCheckedChange = { updateExpiry(expiry.copy(monthYearOnly = it)) }
                        )
                        NoteBox("Leave a field empty and it will not be printed. The last record is saved on this device.")
                    }
                }
            }

            val layoutCard: @Composable () -> Unit = {
                AppCard {
                    CardTitle("Size and layout")
                    SelectField(
                        label = "Label size (width × height)",
                        valueText = if (isCustom) "Custom size" else LabelSize.standard[standardIndex].displayCm,
                        options = allowedSizes.map { it.displayCm } + CUSTOM_SIZE_LABEL,
                        onSelect = {
                            // The last option is "Custom size"; the others are index into allowedSizes.
                            sizeIndex = if (it == allowedSizes.size) CUSTOM_SIZE else LabelSize.standard.indexOf(allowedSizes[it])
                        }
                    )
                    if (isCustom) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DecimalField("Width (cm)", customWidthCm, { customWidthCm = it }, Modifier.weight(1f))
                            DecimalField("Height (cm)", customHeightCm, { customHeightCm = it }, Modifier.weight(1f))
                        }
                        if (labelSize == null) {
                            if (customSize == null) {
                                ErrorText("Enter a size between ${LabelSize.MIN_MM / 10} and ${LabelSize.MAX_MM / 10} cm.")
                            } else {
                                // A valid size that is too small for this type of label.
                                ErrorText("${type.displayName} labels need at least ${type.minimumSizeText}.")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        NumberField("Copies", copies, { copies = it }, Modifier.weight(1f))
                        NumberField("Columns", columns, { columns = it }, Modifier.weight(1f))
                        if (columnCount != null && columnCount > 1) {
                            DecimalField("Gap (cm)", columnGapCm, { columnGapCm = it }, Modifier.weight(1f))
                        }
                    }
                    if (columnCount == null) {
                        ErrorText("Columns must be between 1 and ${LabelJob.MAX_COLUMNS}.")
                    } else if (columnCount > 1) {
                        if (columnGapMm == null) {
                            ErrorText("Column gap must be between 0 and ${LabelJob.MAX_COLUMN_GAP_MM / 10} cm.")
                        } else if (copyCount != null && copyCount > 0) {
                            NoteBox(columnSummary(copyCount, columnCount))
                        }
                    }
                }
            }

            val previewCard: @Composable () -> Unit = {
                PreviewCard(
                    content = previewContent,
                    size = labelSize,
                    columns = columnCount ?: 1,
                    columnGapMm = columnGapMm ?: 0
                )
            }

            val printerCard: @Composable () -> Unit = {
                PrinterCard(
                    printers = printerState.printers,
                    selectedId = printerState.selectedId,
                    onSelect = onSelectPrinter,
                    onRefresh = onRefreshPrinters,
                    onTestPrint = testJob?.takeIf { printerState.canPrint }?.let { job -> { onTestPrint(job) } }
                )
            }

            val printButton: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = when {
                            printerState.isPrinting -> "Printing..."
                            copyCount != null && copyCount > 0 ->
                                "Print $copyCount ${if (copyCount == 1) "label" else "labels"}"

                            else -> "Print"
                        },
                        enabled = canPrint,
                        loading = printerState.isPrinting,
                        onClick = {
                            val job = LabelJob(
                                content = content!!,
                                widthMm = labelSize!!.widthMm,
                                heightMm = labelSize.heightMm,
                                copies = copyCount!!,
                                columns = columnCount!!,
                                columnGapMm = columnGapMm ?: LabelJob.DEFAULT_COLUMN_GAP_MM
                            )
                            if (content is LabelContent.Address) {
                                // Compose draws the address label, so it is drawn here, where there is a window.
                                scope.launch {
                                    preparingLabel = true
                                    try {
                                        val drawn = renderShippingLabelBitmap(
                                            host = view,
                                            data = content.toShippingLabelData(),
                                            widthPx = job.widthMm * LabelBitmapRenderer.DOTS_PER_MM,
                                            heightPx = job.heightMm * LabelBitmapRenderer.DOTS_PER_MM,
                                            senderLogo = content.logo
                                        )
                                        onPrint(job.copy(content = content.copy(rendered = drawn)))
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Log.e("XPrinterLabel", "could not draw the address label", e)
                                        snackbarHostState.showSnackbar("Could not draw the label: ${e.message}")
                                    } finally {
                                        preparingLabel = false
                                    }
                                }
                            } else {
                                onPrint(job)
                            }
                        }
                    )
                }
            }

            Column(Modifier.fillMaxSize()) {
                AppHeader(
                    title = "XPrinter Label",
                    statusText = if (printerState.printers.isNotEmpty()) "Printer ready" else "No printer",
                    statusOk = printerState.printers.isNotEmpty(),
                    horizontalPadding = sidePadding
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = sidePadding, vertical = if (wide) 28.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth()) {
                        if (wide) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                    typeTabs()
                                    detailsCard()
                                    layoutCard()
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                    previewCard()
                                    printerCard()
                                    printButton()
                                }
                            }
                        } else {
                            // The preview stays right under the tabs so it is seen while typing.
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                typeTabs()
                                previewCard()
                                detailsCard()
                                layoutCard()
                                printerCard()
                                printButton()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keeps an Expiry record across rotation and process death. */
private val ExpirySaver = listSaver<LabelContent.Expiry, Any>(
    save = { listOf(it.mrp, it.mfd, it.exp, it.batchNo, it.monthYearOnly) },
    restore = {
        LabelContent.Expiry(
            mrp = it[0] as String,
            mfd = it[1] as String,
            exp = it[2] as String,
            batchNo = it[3] as String,
            monthYearOnly = it[4] as Boolean
        )
    }
)

/** Keeps a [Sender] across rotation and process death. */
private val SenderSaver = listSaver<Sender, String>(
    save = { listOf(it.name, it.contact) },
    restore = { Sender(name = it[0], contact = it[1]) }
)

/** The fields of the form as the label composable takes them. */
private fun LabelContent.Address.toShippingLabelData() = ShippingLabelData(
    senderName = sender.name,
    senderTel = sender.contact,
    issuedDate = parcel.issuedDate,
    orderNo = parcel.orderNo,
    receiverName = receiver.name,
    address = receiver.address,
    phone1 = receiver.phone1,
    phone2 = receiver.phone2,
    district = receiver.district,
    nearestCity = receiver.nearestCity,
    description = parcel.description,
    weight = parcel.weight,
    codAmount = parcel.codAmount
)

/** Keeps a [Receiver] across rotation and process death. */
private val ReceiverSaver = listSaver<Receiver, String>(
    save = { listOf(it.name, it.address, it.phone1, it.phone2, it.district, it.nearestCity) },
    restore = { Receiver(it[0], it[1], it[2], it[3], it[4], it[5]) }
)

/** Keeps a [Parcel] across rotation and process death. */
private val ParcelSaver = listSaver<Parcel, String>(
    save = { listOf(it.issuedDate, it.orderNo, it.description, it.weight, it.codAmount) },
    restore = { Parcel(it[0], it[1], it[2], it[3], it[4]) }
)

/** Today as dd/MM/yyyy, the form a picked date is held in. */
private fun todayText(): String = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

/**
 * The sender block of the label: a logo, the sender's name and the contact number (Tel).
 * All three are saved between launches.
 */
@Composable
private fun SenderCard(
    sender: Sender,
    logo: Bitmap?,
    /** Whether [logo] is the user's own picture; if so, the built-in one can be put back. */
    customLogo: Boolean,
    onChange: (Sender) -> Unit,
    onClear: () -> Unit,
    onChooseLogo: () -> Unit,
    onUseDefaultLogo: () -> Unit
) {
    val c = MaterialTheme.palette
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Sender", Modifier.weight(1f))
            if (!sender.isEmpty) {
                GhostButton("Reset", onClear)
            }
        }
        FieldLabel("Logo")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(shape)
                    .background(c.field)
                    .border(1.5.dp, c.border, shape),
                contentAlignment = Alignment.Center
            ) {
                if (logo != null) {
                    Image(
                        bitmap = logo.asImageBitmap(),
                        contentDescription = "Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(6.dp)
                    )
                } else {
                    Text("No logo", color = c.placeholder, fontSize = 12.sp)
                }
            }
            GhostButton(if (logo == null) "Choose logo" else "Change logo", onChooseLogo)
            if (customLogo) {
                GhostButton("Use built-in logo", onUseDefaultLogo)
            }
        }
        LabeledTextField(
            label = "Sender name",
            value = sender.name,
            onValueChange = { onChange(sender.copy(name = it)) },
            placeholder = "e.g. SCENTEDSAIL PVT"
        )
        LabeledTextField(
            label = "Contact number (Tel)",
            value = sender.contact,
            onValueChange = { onChange(sender.copy(contact = it)) },
            placeholder = "e.g. 077 123 4567",
            keyboardType = KeyboardType.Phone
        )
        NoteBox(
            "Printed under the courier's details: the logo, then the name in bold with the Tel. " +
                "The name, contact number and any logo you choose are saved on this device. " +
                "A black logo on a white background prints best."
        )
    }
}

/** The receiver lines of the courier form: name, address, two phones, district and nearest city. */
@Composable
private fun ReceiverCard(receiver: Receiver, onChange: (Receiver) -> Unit, wide: Boolean) {
    AppCard {
        CardTitle("Receiver (TO)")
        LabeledTextField(
            label = "Receiver name",
            value = receiver.name,
            onValueChange = { onChange(receiver.copy(name = it)) },
            placeholder = "Customer name"
        )
        LabeledTextField(
            label = "Address",
            value = receiver.address,
            onValueChange = { onChange(receiver.copy(address = it)) },
            placeholder = "Street, number, town",
            multiline = true
        )
        val phone1Field: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "Phone no. 01",
                value = receiver.phone1,
                onValueChange = { onChange(receiver.copy(phone1 = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. 077 123 4567",
                keyboardType = KeyboardType.Phone
            )
        }
        val phone2Field: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "Phone no. 02",
                value = receiver.phone2,
                onValueChange = { onChange(receiver.copy(phone2 = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. 071 123 4567",
                keyboardType = KeyboardType.Phone
            )
        }
        val districtField: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "District",
                value = receiver.district,
                onValueChange = { onChange(receiver.copy(district = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. Colombo"
            )
        }
        val nearestCityField: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "Nearest city",
                value = receiver.nearestCity,
                onValueChange = { onChange(receiver.copy(nearestCity = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. Nugegoda"
            )
        }
        // Two to a row only when there is room; stacked on a phone.
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                phone1Field(Modifier.weight(1f))
                phone2Field(Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                districtField(Modifier.weight(1f))
                nearestCityField(Modifier.weight(1f))
            }
        } else {
            phone1Field(Modifier)
            phone2Field(Modifier)
            districtField(Modifier)
            nearestCityField(Modifier)
        }
        NoteBox("Leave a field empty and it stays blank on the label, so you can write it by hand.")
    }
}

/** The parcel lines of the courier form: issued date, order no, description, weight and COD amount. */
@Composable
private fun ParcelCard(parcel: Parcel, onChange: (Parcel) -> Unit, wide: Boolean) {
    AppCard {
        CardTitle("Order details")
        val issuedDateField: @Composable (Modifier) -> Unit = { fieldModifier ->
            DatePickerField(
                label = "Issued date",
                value = parcel.issuedDate,
                onDateSelected = { onChange(parcel.copy(issuedDate = it)) },
                modifier = fieldModifier
            )
        }
        val orderNoField: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "Order no.",
                value = parcel.orderNo,
                onValueChange = { onChange(parcel.copy(orderNo = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. 10234"
            )
        }
        val weightField: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "Weight",
                value = parcel.weight,
                onValueChange = { onChange(parcel.copy(weight = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. 1 kg"
            )
        }
        val codAmountField: @Composable (Modifier) -> Unit = { fieldModifier ->
            LabeledTextField(
                label = "COD amount",
                value = parcel.codAmount,
                onValueChange = { onChange(parcel.copy(codAmount = it)) },
                modifier = fieldModifier,
                placeholder = "e.g. 3,450.00"
            )
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                issuedDateField(Modifier.weight(1f))
                orderNoField(Modifier.weight(1f))
            }
        } else {
            issuedDateField(Modifier)
            orderNoField(Modifier)
        }
        LabeledTextField(
            label = "Description",
            value = parcel.description,
            onValueChange = { onChange(parcel.copy(description = it)) },
            placeholder = "e.g. Item (Perfume)"
        )
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                weightField(Modifier.weight(1f))
                codAmountField(Modifier.weight(1f))
            }
        } else {
            weightField(Modifier)
            codAmountField(Modifier)
        }
        NoteBox(
            "COD is the cash the courier collects; the label prints \"Rs.\" in front of the amount. " +
                "The proof of delivery block (name, NIC number, date, signature), with a box for " +
                "the courier's sticker, is always printed blank for the receiver."
        )
    }
}

/** How copies are spread over the columns, e.g. "9 labels = 5 rows of 2 (last row has 1)". */
private fun columnSummary(copies: Int, columns: Int): String {
    val rows = (copies + columns - 1) / columns
    val lastRow = copies - (rows - 1) * columns
    val base = "$copies labels = $rows rows of $columns"
    return if (lastRow == columns) base else "$base (last row has $lastRow)"
}

/**
 * The label as it will be printed, shown at its physical size on screen (1 mm of
 * label = 1 mm of screen). Rows wider than the screen scroll. With several [columns]
 * the whole row is shown, as the printer receives it.
 *
 * An Expiry label is the exact bitmap that is sent to the printer. An Address label
 * is the same Compose label that is drawn into the printed bitmap.
 */
@Composable
private fun PreviewCard(
    content: LabelContent,
    size: LabelSize?,
    columns: Int,
    columnGapMm: Int
) {
    val palette = MaterialTheme.palette
    val metrics = LocalContext.current.resources.displayMetrics
    val density = LocalDensity.current

    val job = remember(content, size, columns, columnGapMm) {
        size?.let {
            LabelJob(content, it.widthMm, it.heightMm, columns = columns, columnGapMm = columnGapMm)
        }
    }
    val address = content as? LabelContent.Address
    val image = remember(job) {
        job?.takeIf { address == null }?.let { LabelBitmapRenderer.render(it).asImageBitmap() }
    }
    // The platform's own mm unit uses the screen's real pixel density.
    fun mmToDp(mm: Int): Dp = with(density) {
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_MM, mm.toFloat(), metrics).toDp()
    }

    AppCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CardTitle("Preview")
            if (job != null && size != null) {
                Text(
                    text = if (columns == 1) {
                        "Actual size: ${size.displayCm}"
                    } else {
                        "$columns across, ${LabelSize(job.rowWidthMm, size.heightMm).displayCm} per row"
                    },
                    color = palette.mute,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.stage)
        ) {
            if (job == null) {
                Text(
                    "Enter a valid label size to see the preview.",
                    color = palette.mute,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(24.dp)
                )
            } else {
                val viewportWidth = maxWidth - 32.dp
                Box(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 24.dp)
                ) {
                    // Centres a narrow row; a wide one grows past the viewport and scrolls.
                    Box(Modifier.widthIn(min = viewportWidth), contentAlignment = Alignment.Center) {
                        val rowSize = Modifier.size(mmToDp(job.rowWidthMm), mmToDp(job.heightMm))
                        if (address != null) {
                            val labelData = address.toShippingLabelData()
                            Row(
                                rowSize.shadow(3.dp).background(Color.White),
                                horizontalArrangement = Arrangement.spacedBy(mmToDp(job.columnGapMm))
                            ) {
                                repeat(job.columns) {
                                    ShippingLabelSheet(
                                        data = labelData,
                                        modifier = Modifier.size(mmToDp(job.widthMm), mmToDp(job.heightMm)),
                                        senderLogo = address.logo
                                    )
                                }
                            }
                        } else if (image != null) {
                            Image(
                                bitmap = image,
                                contentDescription = "Label preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = rowSize.shadow(3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrinterCard(
    printers: List<UsbPrinterInfo>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onRefresh: () -> Unit,
    /** Null while a test print is not possible (no printer, busy, or no valid label size). */
    onTestPrint: (() -> Unit)?
) {
    AppCard(spacing = 10.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CardTitle("USB printer", Modifier.weight(1f))
            GhostButton("Test print", onClick = { onTestPrint?.invoke() }, enabled = onTestPrint != null)
            GhostButton("Refresh", onRefresh)
        }
        if (printers.isEmpty()) {
            Text(
                "No USB printer found. Connect the printer with an OTG cable, then refresh.",
                color = MaterialTheme.palette.mute,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        }
        printers.forEach { printer ->
            PrinterRow(
                name = printer.name,
                detail = "USB ${printer.id}",
                selected = printer.id == selectedId,
                onClick = { onSelect(printer.id) }
            )
        }
    }
}

/**
 * A date field that opens a date picker. The date is reported as dd/MM/yyyy, or
 * as an empty string when the field is cleared.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerField(
    label: String,
    value: String,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Shows the date as MM/yyyy; the value itself keeps the day. */
    monthYearOnly: Boolean = false
) {
    var showPicker by remember { mutableStateOf(false) }

    DateSelectField(
        label = label,
        value = formatLabelDate(value, monthYearOnly),
        placeholder = "Tap to choose",
        onClick = { showPicker = true },
        onClear = { onDateSelected("") },
        modifier = modifier
    )

    if (showPicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { onDateSelected(formatDate(it)) }
                        showPicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** The date picker reports midnight UTC, so format in UTC to avoid an off-by-one day. */
private fun formatDate(utcMillis: Long): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(utcMillis))

@Composable
private fun DecimalField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LabeledTextField(
        label = label,
        value = value,
        onValueChange = { input ->
            // Digits plus at most one decimal separator, e.g. "4.5".
            val filtered = input.filter { it.isDigit() || it == '.' || it == ',' }
            if (filtered.count { it == '.' || it == ',' } <= 1) onValueChange(filtered.take(5))
        },
        modifier = modifier,
        keyboardType = KeyboardType.Decimal
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LabeledTextField(
        label = label,
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(4)) },
        modifier = modifier,
        keyboardType = KeyboardType.Number
    )
}

@Preview(showBackground = true)
@Composable
private fun LabelScreenPreview() {
    XPrinterLabelTheme {
        LabelScreen(
            printerState = PrinterUiState(
                printers = listOf(UsbPrinterInfo("1-2", "XP-365B")),
                selectedId = "1-2"
            ),
            onRefreshPrinters = {},
            onSelectPrinter = {},
            onPrint = {},
            onTestPrint = {},
            onMessageShown = {}
        )
    }
}
