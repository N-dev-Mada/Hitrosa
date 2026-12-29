package com.example.data.security

import android.graphics.Bitmap
import com.example.data.model.Client
import com.example.ui.components.ImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed class ClientPhotoSearchResult {
    data class Matched(val client: Client, val score: Float) : ClientPhotoSearchResult()
    data class NoMatch(val message: String) : ClientPhotoSearchResult()
    data class NoFaceInQuery(val message: String) : ClientPhotoSearchResult()
    data class Error(val message: String) : ClientPhotoSearchResult()
}

object ClientFaceSearchHelper {

    private val clientDescriptorCache = ConcurrentHashMap<String, FloatArray>()

    fun clearCache() {
        clientDescriptorCache.clear()
    }

    /**
     * Recherche un client enregistré dont la photo correspond au visage humain visible
     * sur [queryBitmap], 100 % hors-ligne via ML Kit Face Detection + descripteurs locaux.
     */
    suspend fun findClientByPhoto(
        queryBitmap: Bitmap,
        clients: List<Client>
    ): ClientPhotoSearchResult = withContext(Dispatchers.Default) {
        val queryOutcome = FaceRecognitionHelper.detectHumanFaceAndExtractDescriptor(
            bitmap = queryBitmap,
            strictEnrollment = false
        )

        val queryDescriptor = when (queryOutcome) {
            is FaceRecognitionHelper.FaceDetectionOutcome.Success -> queryOutcome.descriptor
            is FaceRecognitionHelper.FaceDetectionOutcome.NoFaceDetected,
            is FaceRecognitionHelper.FaceDetectionOutcome.InvalidHumanFace -> {
                return@withContext ClientPhotoSearchResult.NoFaceInQuery(
                    "Aucun visage humain détecté sur cette photo. Utilisez une photo de face plus nette."
                )
            }
            is FaceRecognitionHelper.FaceDetectionOutcome.MultipleFacesDetected -> {
                return@withContext ClientPhotoSearchResult.NoFaceInQuery(
                    "Plusieurs visages détectés : cadrez uniquement le visage du client."
                )
            }
            is FaceRecognitionHelper.FaceDetectionOutcome.Error -> {
                return@withContext ClientPhotoSearchResult.Error(queryOutcome.message)
            }
        }

        val candidatesWithPhotos = clients.filter { client ->
            val path = client.photoUri
            !path.isNullOrBlank() && File(path).exists()
        }
        if (candidatesWithPhotos.isEmpty()) {
            return@withContext ClientPhotoSearchResult.NoMatch(
                "Aucun client enregistré ne possède encore de photo exploitable."
            )
        }

        var bestClient: Client? = null
        var bestScore = Float.NEGATIVE_INFINITY

        for (client in candidatesWithPhotos) {
            val photoPath = client.photoUri ?: continue
            val cacheKey = "${client.id}|$photoPath"
            val cached = clientDescriptorCache[cacheKey]
            val clientDescriptor = if (cached != null) {
                cached
            } else {
                val bmp = withContext(Dispatchers.IO) {
                    ImageHelper.decodeBitmapFromFile(photoPath, 768)
                } ?: continue

                val extracted = try {
                    when (val outcome = FaceRecognitionHelper.detectHumanFaceAndExtractDescriptor(bmp, strictEnrollment = false)) {
                        is FaceRecognitionHelper.FaceDetectionOutcome.Success -> outcome.descriptor
                        else -> null
                    }
                } finally {
                    bmp.recycle()
                }
                if (extracted != null) {
                    clientDescriptorCache[cacheKey] = extracted
                }
                extracted
            } ?: continue

            val score = FaceRecognitionHelper.similarity(queryDescriptor, clientDescriptor)
            if (score > bestScore) {
                bestScore = score
                bestClient = client
            }
        }

        if (bestClient != null && bestScore >= FaceRecognitionHelper.PHOTO_SEARCH_THRESHOLD) {
            ClientPhotoSearchResult.Matched(bestClient, bestScore)
        } else {
            ClientPhotoSearchResult.NoMatch(
                "Aucun client correspondant trouvé pour cette photo."
            )
        }
    }
}
