package de.lau5er.whatsthere.ui.scan

import de.lau5er.whatsthere.data.Locations
import androidx.compose.material3.TextButton
import de.lau5er.whatsthere.ui.theme.OnTurquoise
import de.lau5er.whatsthere.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.data.ProductInfo
import de.lau5er.whatsthere.ui.pantry.AddPantryItemDialog
import de.lau5er.whatsthere.ui.shopping.AddItemDialog
import de.lau5er.whatsthere.data.StoreWithLocations
import de.lau5er.whatsthere.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    productRepository: ProductRepository,
    stores: List<StoreWithLocations> = emptyList(),
    target: String = "shopping",
    onItemConfirmed: (ItemDraft) -> Unit = {},
    suggestNames: suspend (String) -> List<String> = { emptyList() },
    onBack: () -> Unit,
    // Set when linking an existing item: the first scanned code is handed back instead of adding an item.
    onBarcodeLinked: ((barcode: String, product: ProductInfo?) -> Unit)? = null,
    // Consume mode: called for every scanned code; the result is shown and scanning continues.
    onBarcodeConsumed: (suspend (barcode: String) -> String)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var pendingBarcode by remember { mutableStateOf<String?>(null) }
    var suggestedProduct by remember { mutableStateOf<ProductInfo?>(null) }
    var productLookupMessage by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var manualEntry by remember { mutableStateOf(false) }
    var consumeMessage by remember { mutableStateOf<String?>(null) }
    var cameraErrorMessage by remember { mutableStateOf<String?>(null) }
    var cameraRetryKey by remember { mutableIntStateOf(0) }

    lateinit var analyzer: BarcodeAnalyzer
    analyzer = remember {
        BarcodeAnalyzer { barcode ->
            scope.launch {
                if (onBarcodeConsumed != null) {
                    consumeMessage = onBarcodeConsumed(barcode)
                    kotlinx.coroutines.delay(1500)
                    analyzer.reset()
                    return@launch
                }
                val lookup = productRepository.lookupByBarcode(barcode)
                if (onBarcodeLinked != null) {
                    onBarcodeLinked(barcode, lookup.getOrNull())
                    return@launch
                }
                suggestedProduct = lookup.getOrNull()
                productLookupMessage = when {
                    lookup.isFailure -> context.getString(R.string.product_lookup_failed)
                    lookup.getOrNull() == null -> context.getString(R.string.product_not_found)
                    else -> null
                }
                pendingBarcode = barcode
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
        }
    }

    // Show appropriate dialog when barcode is detected
    if (pendingBarcode != null && !showAddDialog) {
        showAddDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.scan_barcode),
                        color = OnTurquoise,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = OnTurquoise
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Turquoise,
                    titleContentColor = OnTurquoise,
                    navigationIconContentColor = OnTurquoise
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (hasPermission) {
                if (cameraErrorMessage == null) {
                    CameraPreview(
                        analyzer = analyzer,
                        retryKey = cameraRetryKey,
                        onError = { cameraErrorMessage = it },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (onBarcodeLinked == null && onBarcodeConsumed == null) {
                        Button(
                            onClick = { manualEntry = true },
                            modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceWhite, contentColor = TextDark)
                        ) { Text(stringResource(R.string.enter_without_barcode)) }
                    }
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(24.dp),
                        shape = RoundedCornerShape(50),
                        color = SurfaceWhite
                    ) {
                        Text(
                            text = consumeMessage ?: stringResource(R.string.point_camera),
                            color = TextDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = cameraErrorMessage.orEmpty(),
                            color = TextDark,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                cameraErrorMessage = null
                                cameraRetryKey++
                            },
                            modifier = Modifier.padding(top = 16.dp)
                        ) {
                            Text(stringResource(R.string.try_again))
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.camera_permission),
                        color = TextDark,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Turquoise,
                            contentColor = OnTurquoise
                        )
                    ) {
                        Text(stringResource(R.string.grant_permission))
                    }
                    if (onBarcodeLinked == null) {
                        TextButton(onClick = { manualEntry = true }) { Text(stringResource(R.string.enter_without_barcode)) }
                    }
                }
            }
        }
    }

    // Entered by hand: the same dialogs without a barcode.
    if (manualEntry) {
        when (target) {
            "pantry" -> AddPantryItemDialog(
                barcode = null, suggestedName = null, lookupMessage = null, suggestedBrand = null,
                suggestedImageUrl = null, stores = stores,
                suggestNames = suggestNames,
                onConfirm = { name, quantity, target, storeId, location ->
                    manualEntry = false
                    onItemConfirmed(ItemDraft(name, quantity, storeId = storeId, targetQuantity = target, location = location))
                },
                onDismiss = { manualEntry = false }
            )
            else -> AddItemDialog(
                barcode = null, suggestedName = null, lookupMessage = null, stores = stores,
                suggestNames = suggestNames,
                onConfirm = { name, quantity, storeId, note, category ->
                    manualEntry = false
                    onItemConfirmed(ItemDraft(name, quantity, storeId = storeId, note = note, category = category))
                },
                onDismiss = { manualEntry = false }
            )
        }
    }

    // Show appropriate dialog based on target
    if (showAddDialog) {
        pendingBarcode?.let { barcode ->
            when (target) {
                "pantry" -> AddPantryItemDialog(
                    barcode = barcode,
                    suggestedName = suggestedProduct?.name,
                    lookupMessage = productLookupMessage,
                    suggestedBrand = suggestedProduct?.brand,
                    suggestedImageUrl = suggestedProduct?.imageUrl,
                    suggestedLocation = Locations.fromCategory(suggestedProduct?.category),
                    stores = stores,
                    onConfirm = { name, quantity, target, storeId, location ->
                        val product = suggestedProduct
                        showAddDialog = false
                        pendingBarcode = null
                        suggestedProduct = null
                        productLookupMessage = null
                        analyzer.reset()
                        onItemConfirmed(ItemDraft(name, quantity, barcode, product?.imageUrl, storeId, target, category = product?.category, location = location))
                    },
                    onDismiss = {
                        showAddDialog = false
                        pendingBarcode = null
                        suggestedProduct = null
                        productLookupMessage = null
                        analyzer.reset()
                    }
                )
                else -> AddItemDialog(
                    barcode = barcode,
                    suggestedName = suggestedProduct?.name,
                    lookupMessage = productLookupMessage,
                    stores = stores,
                    suggestedCategory = suggestedProduct?.category,
                    onConfirm = { name, quantity, storeId, note, category ->
                        showAddDialog = false
                        pendingBarcode = null
                        suggestedProduct = null
                        productLookupMessage = null
                        analyzer.reset()
                        onItemConfirmed(ItemDraft(name, quantity, barcode, storeId = storeId, note = note, category = category))
                    },
                    onDismiss = {
                        showAddDialog = false
                        pendingBarcode = null
                        suggestedProduct = null
                        productLookupMessage = null
                        analyzer.reset()
                    }
                )
            }
        }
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
    val location: String? = null
)
