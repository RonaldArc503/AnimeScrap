package com.ronaldcolocho.losdescuentos.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ronaldcolocho.losdescuentos.data.model.ProductComparison
import com.ronaldcolocho.losdescuentos.data.model.Supermarket

@Composable
fun ComparisonCard(
    comparison: ProductComparison,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Product name
            Text(
                text = comparison.productName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Maxidespensa column
                ProductMiniCard(
                    supermarket = Supermarket.MAXIDESPENSA,
                    price = comparison.maxidespensaProduct?.price,
                    isCheapest = comparison.cheapest == Supermarket.MAXIDESPENSA
                )

                // VS divider
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "VS",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (comparison.priceDifference != null) {
                        val diff = Math.abs(comparison.priceDifference)
                        val isMaxiCheaper = comparison.cheapest == Supermarket.MAXIDESPENSA
                        Icon(
                            imageVector = if (isMaxiCheaper) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                            contentDescription = null,
                            tint = if (isMaxiCheaper)
                                Color(0xFF4CAF50) else Color(0xFFF44336),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isMaxiCheaper) "Más barato" else "Más caro",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isMaxiCheaper)
                                Color(0xFF4CAF50) else Color(0xFFF44336),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Superselectos column
                ProductMiniCard(
                    supermarket = Supermarket.SUPERSELECTOS,
                    price = comparison.superselectosProduct?.price,
                    isCheapest = comparison.cheapest == Supermarket.SUPERSELECTOS
                )
            }
        }
    }
}

@Composable
private fun ProductMiniCard(
    supermarket: Supermarket,
    price: Double?,
    isCheapest: Boolean
) {
    val bgColor = if (supermarket == Supermarket.MAXIDESPENSA)
        Color(0xFFFFF3E0) else Color(0xFFE8F5E9)
    val borderColor = if (isCheapest) Color(0xFF4CAF50) else Color.Transparent

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        tonalElevation = if (isCheapest) 4.dp else 0.dp,
        border = if (isCheapest) androidx.compose.foundation.BorderStroke(2.dp, borderColor) else null,
        modifier = Modifier.width(130.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = supermarket.displayName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (supermarket == Supermarket.MAXIDESPENSA)
                    Color(0xFFE65100) else Color(0xFF2E7D32)
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (price != null) {
                Text(
                    text = "$${String.format("%.2f", price)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
                if (isCheapest) {
                    Surface(
                        color = Color(0xFF4CAF50),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(
                            text = "MEJOR PRECIO",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        )
                    }
                }
            } else {
                Text(
                    text = "N/D",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}