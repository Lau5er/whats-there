package de.lau5er.whatsthere.ui.scan

import de.lau5er.whatsthere.ui.SubPageTopBar
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.lau5er.whatsthere.data.Locations
import de.lau5er.whatsthere.data.ProductInfo
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.pantry.AddPantryItemDialog
import de.lau5er.whatsthere.ui.shopping.AddItemDialog
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.ui.theme.SurfaceWhite
import de.lau5er.whatsthere.ui.theme.TextDark
import de.lau5er.whatsthere.ui.theme.Turquoise
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

// What a scan found (or, with barcode null, an item typed by hand); shown in the add dialog.
private data class ScanResult(
    val barcode: String?,
    val product: ProductInfo? = null,
    val lookupMessage: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    productRepository: ProductRepository,
    stores: List<StoreWithLocations> = emptyList(),
    target: String = "shopping",
    onItemConfirmed: (ItemDraft) -> Unit = {},
    suggestNames: suspend (String) -> List<String> = { emptyList() },
    suggestGroups: suspend (String) -> List<String> = { emptyList() },
    onBack: () -> Unit,
    // Set when linking an existing item: the first scanned code is handed back instead of adding an item.
    onBarcodeLinked: ((barcode: String, product: ProductInfo?) -> Unit)? = null,
    // Consume mode: called for every scanned code; the result is shown and scanning continues.
    onBarcodeConsumed: (suspend (barcode: String) -> String)? = null
) {
    val scope = rememberCoroutineScope()
    val cameraPermission = rememberCameraPermission()
    LaunchedEffect(Unit) {
        if (!cameraPermission.granted) cameraPermission.request()
    }
    // The open add dialog, if any.
    var draft by remember { mutableStateOf<ScanResult?>(null) }
    var consumeMessage by remember { mutableStateOf<String?>(null) }

    lateinit var analyzer: BarcodeAnalyzer
    analyzer = remember {
        BarcodeAnalyzer { barcode ->
            // While a dialog is open, a code the camera happens to see must not open a second one.
            if (draft != null) return@BarcodeAnalyzer
            scope.launch {
                when {
                    onBarcodeConsumed != null -> {
                        consumeMessage = onBarcodeConsumed(barcode)
                        delay(CONSUME_MESSAGE_MS)
                        analyzer.reset()
                    }
                    onBarcodeLinked != null -> onBarcodeLinked(barcode, productRepository.lookupByBarcode(barcode).getOrNull())
                    else -> draft = lookUp(productRepository, barcode)
                }
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { analyzer.close() }
    }
    fun closeDialog(pauseScanning: Boolean) {
        draft = null
        scope.launch {
            // A scanned code is usually still in view: without a pause the dialog would pop up again at once.
            if (pauseScanning) delay(RESCAN_PAUSE_MS)
            analyzer.reset()
        }
    }

    val addsItems = onBarcodeLinked == null && onBarcodeConsumed == null
    Scaffold(topBar = { SubPageTopBar(stringResource(Res.string.scan_barcode), onBack = onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (cameraPermission.granted) {
                CameraArea(
                    analyzer = analyzer,
                    message = consumeMessage,
                    onEnterByHand = if (addsItems) ({ draft = ScanResult(barcode = null) }) else null
                )
            } else {
                PermissionPrompt(
                    onGrant = cameraPermission.request,
                    onEnterByHand = if (onBarcodeLinked == null) ({ draft = ScanResult(barcode = null) }) else null
                )
            }
        }
    }

    draft?.let { result ->
        AddDraftDialog(
            target = target,
            result = result,
            stores = stores,
            suggestNames = suggestNames,
            suggestGroups = suggestGroups,
            onConfirm = {
                closeDialog(pauseScanning = false)
                onItemConfirmed(it)
            },
            onDismiss = { closeDialog(pauseScanning = result.barcode != null) }
        )
    }
}

private suspend fun lookUp(productRepository: ProductRepository, barcode: String): ScanResult {
    val lookup = productRepository.lookupByBarcode(barcode)
    val product = lookup.getOrNull()
    val message = when {
        lookup.isFailure -> getString(Res.string.product_lookup_failed)
        product == null -> getString(Res.string.product_not_found)
        else -> null
    }
    return ScanResult(barcode, product, message)
}

// The camera with its hints, or what went wrong with it and a way to retry.
@Composable
private fun BoxScope.CameraArea(analyzer: BarcodeAnalyzer, message: String?, onEnterByHand: (() -> Unit)?) {
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }
    val error = errorMessage
    if (error != null) {
        Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(error, color = TextDark, textAlign = TextAlign.Center)
            Button(
                onClick = {
                    errorMessage = null
                    retryKey++
                },
                modifier = Modifier.padding(top = 16.dp)
            ) { Text(stringResource(Res.string.try_again)) }
            if (onEnterByHand != null) TextButton(onClick = onEnterByHand) { Text(stringResource(Res.string.enter_without_barcode)) }
        }
        return
    }
    CameraPreview(analyzer = analyzer, retryKey = retryKey, onError = { errorMessage = it }, modifier = Modifier.fillMaxSize())
    if (onEnterByHand != null) {
        Button(
            onClick = onEnterByHand,
            modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = SurfaceWhite, contentColor = TextDark)
        ) { Text(stringResource(Res.string.enter_without_barcode)) }
    }
    Surface(Modifier.align(Alignment.BottomCenter).padding(24.dp), shape = RoundedCornerShape(50), color = SurfaceWhite) {
        Text(
            text = message ?: stringResource(Res.string.point_camera),
            color = TextDark,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun BoxScope.PermissionPrompt(onGrant: () -> Unit, onEnterByHand: (() -> Unit)?) {
    Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(Res.string.camera_permission), color = TextDark, fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onGrant,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(containerColor = Turquoise, contentColor = OnTurquoise)
        ) { Text(stringResource(Res.string.grant_permission)) }
        if (onEnterByHand != null) TextButton(onClick = onEnterByHand) { Text(stringResource(Res.string.enter_without_barcode)) }
    }
}

// The add dialog for the target list, filled with what the scan found.
@Composable
private fun AddDraftDialog(
    target: String,
    result: ScanResult,
    stores: List<StoreWithLocations>,
    suggestNames: suspend (String) -> List<String>,
    suggestGroups: suspend (String) -> List<String>,
    onConfirm: (ItemDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val product = result.product
    // Name suggestions from earlier entries only help when typing a name by hand.
    val suggest = if (result.barcode == null) suggestNames else ({ emptyList() })
    if (target == "pantry") {
        AddPantryItemDialog(
            barcode = result.barcode,
            suggestedName = product?.name,
            lookupMessage = result.lookupMessage,
            suggestedBrand = product?.brand,
            suggestedImageUrl = product?.imageUrl,
            suggestedLocation = Locations.fromCategory(product?.category),
            stores = stores,
            suggestNames = suggest,
            suggestGroups = suggestGroups,
            onConfirm = { name, quantity, targetQuantity, storeId, location, group ->
                onConfirm(
                    ItemDraft(
                        name, quantity, result.barcode, product?.imageUrl, storeId, targetQuantity,
                        category = product?.category, location = location, groupName = group
                    )
                )
            },
            onDismiss = onDismiss
        )
    } else {
        AddItemDialog(
            barcode = result.barcode,
            suggestedName = product?.name,
            lookupMessage = result.lookupMessage,
            stores = stores,
            suggestedCategory = product?.category,
            suggestNames = suggest,
            onConfirm = { name, quantity, storeId, note, category ->
                onConfirm(ItemDraft(name, quantity, result.barcode, storeId = storeId, note = note, category = category))
            },
            onDismiss = onDismiss
        )
    }
}

// What the add dialogs produce; barcode null = entered by hand.
data class ItemDraft(
    val name: String,
    val quantity: Int,
    val barcode: String? = null,
    val imageUrl: String? = null,
    val storeId: String? = null,
    val targetQuantity: Int? = null,
    val note: String? = null,
    val category: String? = null,
    val location: String? = null,
    val groupName: String? = null
)

private const val RESCAN_PAUSE_MS = 2_000L
private const val CONSUME_MESSAGE_MS = 1_500L
