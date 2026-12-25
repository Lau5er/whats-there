package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.network.model.NutritionDto
import de.lau5er.whatsthere.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.lau5er.whatsthere.data.ProductInfo
import de.lau5er.whatsthere.data.ProductRepository
import de.lau5er.whatsthere.ui.formatDecimal
import de.lau5er.whatsthere.ui.theme.TextMedium
import org.jetbrains.compose.resources.stringResource

// Product details from Open Food Facts (ODbL: attribution and a link to the product page are required).
@Composable
fun ProductInfoDialog(barcode: String, productRepository: ProductRepository, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var loading by remember { mutableStateOf(true) }
    var product by remember { mutableStateOf<ProductInfo?>(null) }
    LaunchedEffect(barcode) {
        product = productRepository.lookupByBarcode(barcode).getOrNull()
        loading = false
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(product?.name ?: stringResource(Res.string.product_info)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val p = product
                when {
                    loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    p == null -> Text(stringResource(Res.string.product_info_unavailable), color = TextMedium)
                    else -> ProductDetails(p)
                }
                TextButton(onClick = {
                    uriHandler.openUri("https://world.openfoodfacts.org/product/$barcode")
                }) { Text(stringResource(Res.string.off_attribution), style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } }
    )
}

@Composable
private fun ProductDetails(p: ProductInfo) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        p.imageUrl?.let {
            AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)))
        }
        Column {
            p.brand?.let { Text(it, color = TextMedium) }
            p.quantity?.let { Text(it, color = TextMedium) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        p.nutriScore?.let { Grade(stringResource(Res.string.nutri_score), it) }
        p.novaGroup?.let { Grade(stringResource(Res.string.nova_group), it.toString()) }
        p.environmentalScore?.let { Grade(stringResource(Res.string.environmental_score), it) }
    }
    if (p.allergens.isNotEmpty()) {
        Text(stringResource(Res.string.allergens), fontWeight = FontWeight.Bold)
        Text(p.allergens.joinToString { it.replace('-', ' ') })
    }
    p.nutrition?.let { NutritionTable(it) }
    p.ingredients?.let {
        Text(stringResource(Res.string.ingredients), fontWeight = FontWeight.Bold)
        Text(it, style = MaterialTheme.typography.bodySmall)
    }
}

// Score badge in the usual green-to-red scale (A best).
@Composable
private fun Grade(label: String, grade: String) {
    val color = when (grade.lowercase()) {
        "a", "1" -> Color(0xFF1E8F4E)
        "b", "2" -> Color(0xFF60AC0E)
        "c", "3" -> Color(0xFFC99300)
        "d" -> Color(0xFFE07000)
        else -> Color(0xFFD03A1F)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(36.dp).background(color, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) { Text(grade.uppercase(), color = Color.White, fontWeight = FontWeight.Bold) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMedium, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun NutritionTable(n: NutritionDto) {
    Text(stringResource(Res.string.nutrition_per_100g), fontWeight = FontWeight.Bold)
    listOfNotNull(
        n.energyKcal?.let { stringResource(Res.string.nutrient_energy) to formatDecimal(it, 0) + " kcal" },
        n.fat?.let { stringResource(Res.string.nutrient_fat) to formatDecimal(it, 1) + " g" },
        n.saturatedFat?.let { stringResource(Res.string.nutrient_saturated_fat) to formatDecimal(it, 1) + " g" },
        n.carbohydrates?.let { stringResource(Res.string.nutrient_carbohydrates) to formatDecimal(it, 1) + " g" },
        n.sugars?.let { stringResource(Res.string.nutrient_sugars) to formatDecimal(it, 1) + " g" },
        n.fiber?.let { stringResource(Res.string.nutrient_fiber) to formatDecimal(it, 1) + " g" },
        n.proteins?.let { stringResource(Res.string.nutrient_proteins) to formatDecimal(it, 1) + " g" },
        n.salt?.let { stringResource(Res.string.nutrient_salt) to formatDecimal(it, 2) + " g" }
    ).forEach { (label, value) ->
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f))
            Text(value)
        }
        HorizontalDivider()
    }
}
