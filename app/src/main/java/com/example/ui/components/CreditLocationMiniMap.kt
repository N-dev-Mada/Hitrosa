package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.location.CreditLocationHelper
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object LeafletEsriMapHelper {
    const val ESRI_WORLD_IMAGERY_TILE_URL =
        "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"
    const val LEAFLET_CSS_URL = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"
    const val LEAFLET_JS_URL = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"
    const val LEAFLET_CSS_FALLBACK_URL = "https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.css"
    const val LEAFLET_JS_FALLBACK_URL = "https://cdn.jsdelivr.net/npm/leaflet@1.9.4/dist/leaflet.js"

    fun buildLeafletEsriSatelliteHtml(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float? = null
    ): String {
        val latStr = String.format(Locale.US, "%.6f", latitude)
        val lonStr = String.format(Locale.US, "%.6f", longitude)
        val accMeters = (accuracyMeters ?: 25f).coerceIn(5f, 300f)
        val accStr = String.format(Locale.US, "%.1f", accMeters)

        return """
            <!DOCTYPE html>
            <html lang="fr">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes" />
              <link id="leaflet-css" rel="stylesheet" href="$LEAFLET_CSS_URL" />
              <style>
                html, body, #map {
                  width: 100%;
                  height: 100%;
                  margin: 0;
                  padding: 0;
                  background: #1C3025;
                  overflow: hidden;
                  touch-action: none;
                }
                .leaflet-control-attribution {
                  font-size: 8px !important;
                  background: rgba(11, 18, 24, 0.65) !important;
                  color: rgba(255, 255, 255, 0.78) !important;
                  padding: 1px 4px !important;
                }
                .leaflet-control-attribution a {
                  color: rgba(255, 255, 255, 0.85) !important;
                }
                .leaflet-control-zoom {
                  border: none !important;
                  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.45) !important;
                  margin-top: 8px !important;
                  margin-right: 8px !important;
                }
                .leaflet-control-zoom a {
                  background: rgba(11, 18, 24, 0.82) !important;
                  color: #FFFFFF !important;
                  border-color: rgba(255, 255, 255, 0.16) !important;
                  width: 28px !important;
                  height: 28px !important;
                  line-height: 28px !important;
                  font-size: 16px !important;
                }
                .hitrosa-pin {
                  width: 24px;
                  height: 24px;
                  border-radius: 50%;
                  background: #EA4335;
                  border: 2.5px solid #FFFFFF;
                  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.55);
                }
              </style>
            </head>
            <body>
              <div id="map"></div>
              <script>
                (function() {
                  var cssEl = document.getElementById('leaflet-css');
                  if (cssEl) {
                    cssEl.onerror = function() {
                      var fb = document.createElement('link');
                      fb.rel = 'stylesheet';
                      fb.href = '$LEAFLET_CSS_FALLBACK_URL';
                      document.head.appendChild(fb);
                    };
                  }
                })();
                function notifyMapReady() {
                  try {
                    if (window.HitrosaMapBridge && window.HitrosaMapBridge.onMapReady) {
                      window.HitrosaMapBridge.onMapReady();
                    }
                  } catch (_) {}
                }
                function notifyMapError() {
                  try {
                    if (window.HitrosaMapBridge && window.HitrosaMapBridge.onMapError) {
                      window.HitrosaMapBridge.onMapError();
                    }
                  } catch (_) {}
                }
                function notifyTilesLoaded() {
                  try {
                    if (window.HitrosaMapBridge && window.HitrosaMapBridge.onTilesLoaded) {
                      window.HitrosaMapBridge.onTilesLoaded();
                    }
                  } catch (_) {}
                }
                window.onerror = function() {
                  notifyMapError();
                  return true;
                };
                function initHitrosaMap() {
                  try {
                    if (typeof L === 'undefined') {
                      notifyMapError();
                      return;
                    }
                    var map = L.map('map', {
                      center: [$latStr, $lonStr],
                      zoom: 16,
                      minZoom: 3,
                      maxZoom: 19,
                      zoomControl: false,
                      dragging: true,
                      touchZoom: true,
                      scrollWheelZoom: true,
                      doubleClickZoom: true,
                      boxZoom: true,
                      tap: true,
                      keyboard: true,
                      inertia: true
                    });
                    L.control.zoom({ position: 'topright' }).addTo(map);
                    notifyMapReady();

                    var loadedCount = 0;
                    var errorCount = 0;
                    var tileLayer = L.tileLayer('$ESRI_WORLD_IMAGERY_TILE_URL', {
                      minZoom: 3,
                      maxZoom: 19,
                      maxNativeZoom: 18,
                      attribution: 'Esri World Imagery'
                    });
                    tileLayer.on('tileload', function() {
                      loadedCount++;
                      if (loadedCount === 1) {
                        notifyTilesLoaded();
                      }
                    });
                    tileLayer.on('load', function() {
                      if (loadedCount > 0) {
                        notifyTilesLoaded();
                      }
                    });
                    tileLayer.on('tileerror', function() {
                      errorCount++;
                      if (loadedCount === 0 && errorCount >= 6) {
                        notifyMapError();
                      }
                    });
                    tileLayer.addTo(map);

                    L.circle([$latStr, $lonStr], {
                      radius: $accStr,
                      color: '#38BDF8',
                      weight: 1.5,
                      fillColor: '#38BDF8',
                      fillOpacity: 0.16
                    }).addTo(map);
                    var pinIcon = L.divIcon({
                      className: '',
                      html: '<div class="hitrosa-pin"></div>',
                      iconSize: [24, 24],
                      iconAnchor: [12, 12]
                    });
                    L.marker([$latStr, $lonStr], { icon: pinIcon, interactive: false }).addTo(map);
                  } catch (e) {
                    notifyMapError();
                  }
                }
                function loadFallbackLeaflet() {
                  var s = document.createElement('script');
                  s.src = '$LEAFLET_JS_FALLBACK_URL';
                  s.onload = initHitrosaMap;
                  s.onerror = notifyMapError;
                  document.body.appendChild(s);
                }
              </script>
              <script src="$LEAFLET_JS_URL" onload="initHitrosaMap()" onerror="loadFallbackLeaflet()"></script>
            </body>
            </html>
        """.trimIndent()
    }

    @Suppress("DEPRECATION")
    fun isDeviceOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val activeNetwork = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            false
        }
    }
}

private class HitrosaLeafletBridge(
    private val onReady: () -> Unit,
    private val onLoaded: () -> Unit,
    private val onFailed: () -> Unit
) {
    @JavascriptInterface
    fun onMapReady() {
        onReady()
    }

    @JavascriptInterface
    fun onTilesLoaded() {
        onLoaded()
    }

    @JavascriptInterface
    fun onMapError() {
        onFailed()
    }
}

/**
 * Carte satellite interactive propulsée par Leaflet + Esri World Imagery lorsque la
 * connexion est disponible (pan, zoom tactile, contrôles +/-), avec repli propre sur
 * un rendu satellite hors-ligne sans erreur bloquante.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun CreditLocationMiniMap(
    latitude: Double,
    longitude: Double,
    accuracyMeters: Float? = null,
    locationLabel: String? = null,
    height: Dp = 156.dp,
    onOpenExternalMap: (() -> Unit)? = null,
    testTag: String = "credit_location_minimap",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isInInspection = LocalInspectionMode.current

    val isOnline = remember(context, latitude, longitude, isInInspection) {
        !isInInspection &&
            !isRunningUnderRobolectric() &&
            LeafletEsriMapHelper.isDeviceOnline(context)
    }
    var leafletMapReady by remember(latitude, longitude, isOnline) { mutableStateOf(false) }
    var leafletTilesLoaded by remember(latitude, longitude, isOnline) { mutableStateOf(false) }
    var leafletFailed by remember(latitude, longitude, isOnline) { mutableStateOf(!isOnline) }

    LaunchedEffect(latitude, longitude, isOnline) {
        if (!isOnline) {
            leafletFailed = true
            return@LaunchedEffect
        }
        delay(12_000L)
        if (!leafletTilesLoaded) {
            leafletFailed = true
        }
    }

    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val accuracyText = CreditLocationHelper.formatAccuracy(accuracyMeters)
    val bottomSummary = locationLabel?.trim()?.takeIf { it.isNotBlank() } ?: "Aperçu hors-ligne"
    val showLiveLeaflet = isOnline && !leafletFailed

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1C3025))
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .then(
                if (onOpenExternalMap != null && !showLiveLeaflet) {
                    Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenExternalMap()
                    }
                } else {
                    Modifier
                }
            )
            .testTag(testTag)
    ) {
        // Couche de repli hors-ligne visible uniquement tant que Leaflet n'a pas démarré ou en cas de perte réseau
        OfflineSatelliteCanvasLayer(
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters,
            showPin = !leafletTilesLoaded || leafletFailed
        )

        // Couche Leaflet + Esri World Imagery interactive en ligne
        if (showLiveLeaflet) {
            val mapHtml = remember(latitude, longitude, accuracyMeters) {
                LeafletEsriMapHelper.buildLeafletEsriSatelliteHtml(
                    latitude = latitude,
                    longitude = longitude,
                    accuracyMeters = accuracyMeters
                )
            }
            val webViewHolder = remember { arrayOfNulls<WebView>(1) }

            DisposableEffect(Unit) {
                onDispose {
                    webViewHolder[0]?.let { wv ->
                        runCatching {
                            wv.stopLoading()
                            wv.removeJavascriptInterface("HitrosaMapBridge")
                            wv.destroy()
                        }
                    }
                    webViewHolder[0] = null
                }
            }

            AndroidView(
                factory = { ctx ->
                    try {
                        WebView(ctx).apply {
                            setBackgroundColor(AndroidColor.rgb(28, 48, 37))
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadsImagesAutomatically = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = false
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            setOnTouchListener { v, event ->
                                when (event.actionMasked) {
                                    MotionEvent.ACTION_DOWN,
                                    MotionEvent.ACTION_MOVE,
                                    MotionEvent.ACTION_POINTER_DOWN -> {
                                        v.parent?.requestDisallowInterceptTouchEvent(true)
                                    }
                                    MotionEvent.ACTION_UP,
                                    MotionEvent.ACTION_CANCEL -> {
                                        v.parent?.requestDisallowInterceptTouchEvent(false)
                                    }
                                }
                                false
                            }
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = true

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true && !leafletTilesLoaded) {
                                        leafletFailed = true
                                    }
                                }

                                override fun onReceivedHttpError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    errorResponse: WebResourceResponse?
                                ) {
                                    if (request?.isForMainFrame == true &&
                                        !leafletTilesLoaded &&
                                        (errorResponse?.statusCode ?: 500) >= 400
                                    ) {
                                        leafletFailed = true
                                    }
                                }
                            }
                            addJavascriptInterface(
                                HitrosaLeafletBridge(
                                    onReady = {
                                        post {
                                            leafletMapReady = true
                                        }
                                    },
                                    onLoaded = {
                                        post {
                                            leafletMapReady = true
                                            leafletTilesLoaded = true
                                            leafletFailed = false
                                        }
                                    },
                                    onFailed = {
                                        post {
                                            leafletFailed = true
                                        }
                                    }
                                ),
                                "HitrosaMapBridge"
                            )
                            loadDataWithBaseURL(
                                "https://server.arcgisonline.com/",
                                mapHtml,
                                "text/html",
                                "UTF-8",
                                null
                            )
                            webViewHolder[0] = this
                        }
                    } catch (_: Exception) {
                        leafletFailed = true
                        android.view.View(ctx)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if ((leafletMapReady || leafletTilesLoaded) && !leafletFailed) 1f else 0f }
            )
        }

        // Badge haut gauche : Leaflet Esri Satellite en ligne ou repli hors-ligne
        Surface(
            color = Color(0xFF0B1218).copy(alpha = 0.78f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SatelliteAlt,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(11.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                val badgeText = when {
                    showLiveLeaflet && leafletTilesLoaded && accuracyText != null ->
                        "Esri Satellite • $accuracyText"
                    showLiveLeaflet && leafletTilesLoaded ->
                        "Esri Satellite • Leaflet"
                    showLiveLeaflet ->
                        "Esri Satellite • Chargement..."
                    accuracyText != null ->
                        "Vue satellite • $accuracyText"
                    else ->
                        "Vue satellite • Hors-ligne"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }

        // Barre inférieure : libellé propre + ouvrir dans Maps externe
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF0B1218).copy(alpha = 0.78f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(
                    text = bottomSummary,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }

            if (onOpenExternalMap != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenExternalMap()
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Ouvrir",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Ouvrir dans l'application de cartes",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineSatelliteCanvasLayer(
    latitude: Double,
    longitude: Double,
    accuracyMeters: Float?,
    showPin: Boolean
) {
    val satBaseTop = Color(0xFF17281F)
    val satBaseMid = Color(0xFF1C3025)
    val satBaseBottom = Color(0xFF132119)
    val satForestDeep = Color(0xFF142E1D)
    val satCanopyMid = Color(0xFF244930)
    val satCanopyLight = Color(0xFF335F3C)
    val satEarthPatch = Color(0xFF424738)
    val satPlotPatch = Color(0xFF2B3A2C)
    val satWaterTint = Color(0xFF183642)
    val satRoofShadow = Color(0xFF0A110E)
    val satRoofLight = Color(0xFF7A766D)
    val satRoofWarm = Color(0xFF8B6A56)
    val satRoofSlate = Color(0xFF5D666D)
    val satRoadDark = Color(0xFF23292C)
    val satRoadShoulder = Color(0xFF4B524B)
    val satRoadDash = Color(0xFFD6D8CE).copy(alpha = 0.28f)
    val satContour = Color(0xFFFFFFFF).copy(alpha = 0.05f)
    val satGrid = Color(0xFFFFFFFF).copy(alpha = 0.06f)
    val pinSatelliteRed = Color(0xFFEA4335)

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f, h / 2f)

            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(satBaseTop, satBaseMid, satBaseBottom),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            val seedA = abs(sin(latitude * 127.1 + longitude * 311.7)).toFloat()
            val seedB = abs(cos(longitude * 269.5 - latitude * 183.3)).toFloat()

            val terrainPatches = listOf(
                Triple(Offset(w * (0.03f + 0.12f * seedA), h * 0.05f), Size(w * 0.36f, h * 0.44f), satForestDeep),
                Triple(Offset(w * (0.50f + 0.09f * seedB), h * 0.07f), Size(w * 0.44f, h * 0.40f), satEarthPatch),
                Triple(Offset(w * 0.10f, h * (0.48f + 0.07f * seedB)), Size(w * 0.38f, h * 0.45f), satPlotPatch),
                Triple(Offset(w * (0.54f - 0.08f * seedA), h * 0.50f), Size(w * 0.40f, h * 0.44f), satCanopyMid)
            )
            terrainPatches.forEach { (pos, sz, col) ->
                drawRoundRect(
                    color = col.copy(alpha = 0.78f),
                    topLeft = pos,
                    size = sz,
                    cornerRadius = CornerRadius(26f, 26f)
                )
            }

            val waterway = Path().apply {
                moveTo(w * (0.78f + 0.08f * seedB), 0f)
                quadraticTo(w * 0.72f, h * 0.45f, w * (0.86f - 0.06f * seedA), h)
            }
            drawPath(
                path = waterway,
                color = satWaterTint.copy(alpha = 0.65f),
                style = Stroke(width = 14f, cap = StrokeCap.Round)
            )

            for (i in 0 until 16) {
                val fx = (((seedA * (i + 3) * 23.7f) + i * 0.17f) % 0.90f) + 0.05f
                val fy = (((seedB * (i + 5) * 17.3f) + i * 0.13f) % 0.84f) + 0.08f
                val r = (9f + ((i * 7) % 13)).coerceAtMost(22f)
                val cx = w * fx
                val cy = h * fy
                drawCircle(
                    color = satRoofShadow.copy(alpha = 0.28f),
                    radius = r,
                    center = Offset(cx + 3f, cy + 3f)
                )
                drawCircle(
                    color = if (i % 2 == 0) satCanopyLight.copy(alpha = 0.56f) else satForestDeep.copy(alpha = 0.72f),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }

            val buildingSpecs = listOf(
                Offset(w * (0.15f + 0.05f * seedA), h * 0.20f) to Size(22f, 13f),
                Offset(w * (0.28f + 0.04f * seedB), h * 0.27f) to Size(16f, 20f),
                Offset(w * (0.64f - 0.04f * seedA), h * 0.19f) to Size(24f, 14f),
                Offset(w * (0.74f - 0.04f * seedB), h * 0.68f) to Size(20f, 15f),
                Offset(w * (0.21f + 0.04f * seedA), h * 0.71f) to Size(25f, 12f),
                Offset(w * 0.56f, h * (0.61f - 0.05f * seedB)) to Size(18f, 14f)
            )
            buildingSpecs.forEachIndexed { idx, (pos, sz) ->
                drawRect(
                    color = satRoofShadow.copy(alpha = 0.62f),
                    topLeft = Offset(pos.x + 3.5f, pos.y + 3.5f),
                    size = sz
                )
                val roofColor = when (idx % 3) {
                    0 -> satRoofWarm
                    1 -> satRoofLight
                    else -> satRoofSlate
                }
                drawRect(color = roofColor, topLeft = pos, size = sz)
                drawLine(
                    color = Color.White.copy(alpha = 0.18f),
                    start = Offset(pos.x, pos.y + sz.height / 2f),
                    end = Offset(pos.x + sz.width, pos.y + sz.height / 2f),
                    strokeWidth = 1f
                )
            }

            val tilt = (seedA - 0.5f) * 0.22f
            val mainAxis = Path().apply {
                moveTo(0f, center.y + h * tilt)
                quadraticTo(w * 0.5f, center.y - h * 0.06f, w, center.y - h * tilt)
            }
            drawPath(
                path = mainAxis,
                color = satRoadShoulder.copy(alpha = 0.72f),
                style = Stroke(width = 13f, cap = StrokeCap.Round)
            )
            drawPath(
                path = mainAxis,
                color = satRoadDark,
                style = Stroke(width = 8.5f, cap = StrokeCap.Round)
            )
            drawPath(
                path = mainAxis,
                color = satRoadDash,
                style = Stroke(
                    width = 1.2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                )
            )

            val crossAxis = Path().apply {
                moveTo(center.x - w * tilt * 0.6f, 0f)
                quadraticTo(center.x + w * 0.04f, h * 0.5f, center.x + w * tilt * 0.6f, h)
            }
            drawPath(
                path = crossAxis,
                color = satRoadShoulder.copy(alpha = 0.58f),
                style = Stroke(width = 9f, cap = StrokeCap.Round)
            )
            drawPath(
                path = crossAxis,
                color = satRoadDark.copy(alpha = 0.92f),
                style = Stroke(width = 5.5f, cap = StrokeCap.Round)
            )

            drawCircle(
                color = satContour,
                radius = minOf(w, h) * 0.42f,
                center = center,
                style = Stroke(width = 1.2f)
            )
            for (c in 1 until 5) {
                val x = w * c / 5f
                drawLine(satGrid, Offset(x, 0f), Offset(x, h), strokeWidth = 0.7f)
            }
            for (r in 1 until 4) {
                val y = h * r / 4f
                drawLine(satGrid, Offset(0f, y), Offset(w, y), strokeWidth = 0.7f)
            }

            val normAcc = ((accuracyMeters ?: 25f).coerceIn(8f, 150f) - 8f) / 142f
            val accuracyRadius = minOf(w, h) * (0.16f + 0.17f * normAcc)
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.16f),
                radius = accuracyRadius,
                center = center
            )
            drawCircle(
                color = Color(0xFF38BDF8).copy(alpha = 0.68f),
                radius = accuracyRadius,
                center = center,
                style = Stroke(width = 1.6f)
            )

            if (showPin) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.40f),
                    radius = 12f,
                    center = Offset(center.x + 2f, center.y + 4f)
                )
            }
        }

        if (showPin) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(pinSatelliteRed)
                    .border(2.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = "Position satellite de l'opération",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun isRunningUnderRobolectric(): Boolean {
    return Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
}
