package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.crypto.CryptoSecurity
import com.example.data.location.CreditLocationHelper
import com.example.data.model.Client
import com.example.data.model.TransactionEntity
import com.example.ui.theme.appColors
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReceiptSuccessDialog(
    client: Client,
    transaction: TransactionEntity,
    receiptText: String,
    currency: String = "Ar",
    shopFacebook: String = "",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appColors = MaterialTheme.appColors
    val refCode = CryptoSecurity.generateReferenceCode(transaction.id, transaction.type)
    val numberFormatter = NumberFormat.getNumberInstance(Locale.FRANCE)
    val isCredit = transaction.type == "CREDIT"

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    WhatsAppHelper.shareGeneral(context, receiptText, "Partager le reçu")
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isCredit) MaterialTheme.colorScheme.primary else appColors.paidSolid,
                    contentColor = if (isCredit) MaterialTheme.colorScheme.onPrimary else appColors.onPaidSolid
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Partager le reçu")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer")
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (isCredit) MaterialTheme.colorScheme.primaryContainer else appColors.paidContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isCredit) MaterialTheme.colorScheme.primary else appColors.paidText,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    HitrosaScreenTitle(
                        text = if (isCredit) "Crédit Enregistré !" else "Payement Enregistré !",
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Réf. $refCode",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "L'opération a été enregistrée dans le carnet client.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Client :", style = MaterialTheme.typography.bodySmall)
                            Text(
                                client.nomComplet,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        val dateTimeStr = SimpleDateFormat("dd/MM/yyyy • HH:mm", Locale.getDefault())
                            .format(Date(transaction.dateCredit))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Date & heure :", style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = dateTimeStr,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("receipt_timestamp")
                            )
                        }
                        if (shopFacebook.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Facebook :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    shopFacebook,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (isCredit) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total Facture :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${numberFormatter.format(transaction.grandTotal)} $currency",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Acompte payé :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${numberFormatter.format(transaction.acompteVerse)} $currency",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("RESTANT DÛ :", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = appColors.creditText)
                                Text(
                                    "${numberFormatter.format(transaction.resteAPayer)} $currency",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.creditText
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Mode :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    transaction.raison ?: "Espèces",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Dette Antérieure :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    "${numberFormatter.format(transaction.acompteVerse)} $currency",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Montant Réglé :", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = appColors.paidText)
                                Text(
                                    "-${numberFormatter.format(transaction.grandTotal)} $currency",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = appColors.paidText
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "RESTANT DÛ :",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (transaction.resteAPayer == 0L) appColors.paidText else appColors.creditText
                                )
                                Text(
                                    if (transaction.resteAPayer == 0L) "0 $currency (SOLDÉ ✅)" else "${numberFormatter.format(transaction.resteAPayer)} $currency",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (transaction.resteAPayer == 0L) appColors.paidText else appColors.creditText
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        val lat = transaction.locationLatitude
                        val lon = transaction.locationLongitude
                        if (lat != null && lon != null) {
                            val locSummary = CreditLocationHelper.displayAddressOrFallback(transaction.locationLabel)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Adresse :", style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = locSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("receipt_location_address")
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            CreditLocationMiniMap(
                                latitude = lat,
                                longitude = lon,
                                accuracyMeters = transaction.locationAccuracy,
                                locationLabel = transaction.locationLabel,
                                height = 112.dp,
                                onOpenExternalMap = {
                                    CreditLocationHelper.openInMaps(context, lat, lon, transaction.locationLabel)
                                },
                                testTag = "receipt_location_minimap"
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        CreditLocationHelper.copyCoordinates(context, lat, lon)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("receipt_copy_location_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copier les coordonnées",
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copier", style = MaterialTheme.typography.labelMedium)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        CreditLocationHelper.openInMaps(context, lat, lon, transaction.locationLabel)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("receipt_open_map_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Map,
                                        contentDescription = "Ouvrir dans l'application de cartes",
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Carte", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Localisation :", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = CreditLocationHelper.statusDisplayText(transaction.locationStatus),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    )
}
