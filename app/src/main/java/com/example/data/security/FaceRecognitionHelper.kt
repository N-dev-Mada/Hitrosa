package com.example.data.security

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object FaceRecognitionHelper {

    private const val PATCH_SIZE = 16
    private const val PATCH_LEN = PATCH_SIZE * PATCH_SIZE // 256
    private const val GEO_LEN = 10
    const val TEMPLATE_LENGTH = PATCH_LEN + GEO_LEN
    const val MATCH_THRESHOLD = 0.62f
    const val STRONG_MATCH_THRESHOLD = 0.72f
    const val UNLOCK_MATCH_THRESHOLD = 0.53f
    const val UNLOCK_STRONG_MATCH_THRESHOLD = 0.63f
    const val PHOTO_SEARCH_THRESHOLD = 0.56f
    private const val MIN_FACE_PATCH_NORM_ENROLL = 104f
    private const val MIN_FACE_PATCH_NORM_UNLOCK = 50f
    private const val ENROLL_MIN_SHARPNESS = 7.5f
    private const val ENROLL_MIN_LUMINANCE = 42f
    private const val ENROLL_MAX_LUMINANCE = 228f
    private const val ENROLL_MIN_CONTRAST_STD = 14f

    enum class FrameQuality {
        OK,
        NOT_FRONTAL,
        EYES_CLOSED,
        TOO_SMALL,
        NOT_CENTERED,
        BLURRY,
        LOW_LIGHTING,
        NOT_A_HUMAN_FACE
    }

    enum class HumanFaceValidationResult {
        VALID,
        TOO_SMALL,
        NOT_CENTERED,
        INVALID_PROPORTIONS,
        NOT_FRONTAL,
        MISSING_FACIAL_FEATURES,
        EYES_CLOSED,
        BLURRY,
        LOW_CONTRAST
    }

    data class CropQualityMetrics(
        val meanLuminance: Float,
        val contrastStdDev: Float,
        val sharpnessScore: Float
    )

    sealed class FaceDetectionOutcome {
        data class Success(val descriptor: FloatArray) : FaceDetectionOutcome()
        data object NoFaceDetected : FaceDetectionOutcome()
        data object MultipleFacesDetected : FaceDetectionOutcome()
        data class InvalidHumanFace(val reason: HumanFaceValidationResult) : FaceDetectionOutcome()
        data class Error(val message: String) : FaceDetectionOutcome()
    }

    /**
     * Mesure la netteté (gradient d'intensité moyen sur un recadrage normalisé 48x48),
     * la luminosité moyenne et le contraste du visage détecté.
     */
    fun evaluateCropSharpnessAndBrightness(
        bitmap: Bitmap,
        boundingBox: Rect
    ): CropQualityMetrics {
        val left = boundingBox.left.coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val top = boundingBox.top.coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val right = boundingBox.right.coerceIn(left + 1, bitmap.width.coerceAtLeast(left + 1))
        val bottom = boundingBox.bottom.coerceIn(top + 1, bitmap.height.coerceAtLeast(top + 1))
        val w = right - left
        val h = bottom - top
        if (w < 16 || h < 16 || bitmap.width < 16 || bitmap.height < 16) {
            return CropQualityMetrics(0f, 0f, 0f)
        }

        val sampleSize = 48
        val crop = Bitmap.createBitmap(bitmap, left, top, w, h)
        val scaled = if (crop.width == sampleSize && crop.height == sampleSize) {
            crop
        } else {
            Bitmap.createScaledBitmap(crop, sampleSize, sampleSize, true).also {
                crop.recycle()
            }
        }

        val lum = FloatArray(sampleSize * sampleSize)
        var sum = 0.0
        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val px = scaled.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val l = (0.299 * r + 0.587 * g + 0.114 * b).toFloat()
                lum[y * sampleSize + x] = l
                sum += l
            }
        }
        scaled.recycle()

        val mean = (sum / lum.size).toFloat()
        var varSq = 0.0
        for (l in lum) {
            val d = l - mean
            varSq += d * d
        }
        val stdDev = sqrt(varSq / lum.size).toFloat()

        var gradSqSum = 0.0
        var gradCount = 0
        for (y in 0 until sampleSize - 1) {
            for (x in 0 until sampleSize - 1) {
                val c = lum[y * sampleSize + x]
                val gx = c - lum[y * sampleSize + (x + 1)]
                val gy = c - lum[(y + 1) * sampleSize + x]
                gradSqSum += 0.5 * (gx * gx + gy * gy)
                gradCount++
            }
        }
        val sharpness = if (gradCount > 0) sqrt(gradSqSum / gradCount).toFloat() else 0f
        return CropQualityMetrics(
            meanLuminance = mean,
            contrastStdDev = stdDev,
            sharpnessScore = sharpness
        )
    }

    /**
     * Validation purement géométrique et anatomique d'un visage humain détecté.
     * En mode enregistrement (strictEnrollment = true), exige un cadrage centré,
     * un visage bien de face, net et complet.
     */
    fun validateHumanFaceGeometry(
        boundingBox: Rect,
        imageWidth: Int,
        imageHeight: Int,
        leftEye: PointF?,
        rightEye: PointF?,
        noseBase: PointF?,
        mouthPoint: PointF?,
        headEulerAngleX: Float,
        headEulerAngleY: Float,
        headEulerAngleZ: Float,
        leftEyeOpenProbability: Float?,
        rightEyeOpenProbability: Float?,
        minBoxRatio: Float = 0.18f,
        strictEnrollment: Boolean = true
    ): HumanFaceValidationResult {
        if (imageWidth <= 0 || imageHeight <= 0) return HumanFaceValidationResult.INVALID_PROPORTIONS
        val boxW = boundingBox.width().toFloat()
        val boxH = boundingBox.height().toFloat()
        val effectiveMinRatio = if (strictEnrollment) max(minBoxRatio, 0.18f) else min(minBoxRatio, 0.11f)
        if (boxW < imageWidth * effectiveMinRatio || boxH < imageHeight * effectiveMinRatio) {
            return HumanFaceValidationResult.TOO_SMALL
        }
        val aspect = boxW / boxH
        val minAspect = if (strictEnrollment) 0.58f else 0.45f
        val maxAspect = if (strictEnrollment) 1.38f else 1.65f
        if (aspect < minAspect || aspect > maxAspect) {
            return HumanFaceValidationResult.INVALID_PROPORTIONS
        }

        if (strictEnrollment) {
            // Vérifie que le visage n'est pas coupé sur les bords et reste centré
            val edgeTolX = imageWidth * 0.02f
            val edgeTolY = imageHeight * 0.02f
            if (boundingBox.left < -edgeTolX ||
                boundingBox.top < -edgeTolY ||
                boundingBox.right > imageWidth + edgeTolX ||
                boundingBox.bottom > imageHeight + edgeTolY
            ) {
                return HumanFaceValidationResult.NOT_CENTERED
            }
            val centerOffsetX = abs(boundingBox.exactCenterX() - imageWidth / 2f)
            val centerOffsetY = abs(boundingBox.exactCenterY() - imageHeight / 2f)
            if (centerOffsetX > imageWidth * 0.25f || centerOffsetY > imageHeight * 0.26f) {
                return HumanFaceValidationResult.NOT_CENTERED
            }
        }

        val maxYaw = if (strictEnrollment) 16f else 34f
        val maxRoll = if (strictEnrollment) 15f else 28f
        val maxPitch = if (strictEnrollment) 16f else 32f
        if (abs(headEulerAngleY) > maxYaw || abs(headEulerAngleZ) > maxRoll || abs(headEulerAngleX) > maxPitch) {
            return HumanFaceValidationResult.NOT_FRONTAL
        }

        if (strictEnrollment) {
            if (leftEye == null || rightEye == null || noseBase == null || mouthPoint == null) {
                return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
            }

            val tolX = boxW * 0.10f
            val tolY = boxH * 0.10f
            val points = listOf(leftEye, rightEye, noseBase, mouthPoint)
            val allInsideBox = points.all { p ->
                p.x >= (boundingBox.left - tolX) &&
                    p.x <= (boundingBox.right + tolX) &&
                    p.y >= (boundingBox.top - tolY) &&
                    p.y <= (boundingBox.bottom + tolY)
            }
            if (!allInsideBox) {
                return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
            }

            val eyeDist = hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y)
            if (eyeDist < boxW * 0.22f) {
                return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
            }

            val eyeMidY = (leftEye.y + rightEye.y) / 2f
            if (noseBase.y <= eyeMidY + boxH * 0.04f) {
                return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
            }
            if (mouthPoint.y <= noseBase.y + boxH * 0.03f) {
                return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
            }

            if ((leftEyeOpenProbability != null && leftEyeOpenProbability < 0.28f) ||
                (rightEyeOpenProbability != null && rightEyeOpenProbability < 0.28f)
            ) {
                return HumanFaceValidationResult.EYES_CLOSED
            }
        } else {
            // Mode déverrouillage assoupli : vérifie uniquement la cohérence des repères disponibles
            if (leftEye != null && rightEye != null) {
                val eyeDist = hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y)
                if (eyeDist < boxW * 0.15f) {
                    return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
                }
                val eyeMidY = (leftEye.y + rightEye.y) / 2f
                if (noseBase != null && noseBase.y <= eyeMidY) {
                    return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
                }
                if (noseBase != null && mouthPoint != null && mouthPoint.y <= noseBase.y) {
                    return HumanFaceValidationResult.MISSING_FACIAL_FEATURES
                }
            }
            if ((leftEyeOpenProbability != null && leftEyeOpenProbability < 0.08f) &&
                (rightEyeOpenProbability != null && rightEyeOpenProbability < 0.08f)
            ) {
                return HumanFaceValidationResult.EYES_CLOSED
            }
        }

        return HumanFaceValidationResult.VALID
    }

    fun evaluateHumanFaceForEnrollment(face: Face, bitmap: Bitmap): HumanFaceValidationResult {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val noseBase = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthPoint = resolveMouthPoint(face)

        val geoCheck = validateHumanFaceGeometry(
            boundingBox = face.boundingBox,
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
            leftEye = leftEye,
            rightEye = rightEye,
            noseBase = noseBase,
            mouthPoint = mouthPoint,
            headEulerAngleX = face.headEulerAngleX,
            headEulerAngleY = face.headEulerAngleY,
            headEulerAngleZ = face.headEulerAngleZ,
            leftEyeOpenProbability = face.leftEyeOpenProbability,
            rightEyeOpenProbability = face.rightEyeOpenProbability,
            minBoxRatio = 0.18f,
            strictEnrollment = true
        )
        if (geoCheck != HumanFaceValidationResult.VALID) return geoCheck

        val metrics = evaluateCropSharpnessAndBrightness(bitmap, face.boundingBox)
        if (metrics.meanLuminance < ENROLL_MIN_LUMINANCE ||
            metrics.meanLuminance > ENROLL_MAX_LUMINANCE ||
            metrics.contrastStdDev < ENROLL_MIN_CONTRAST_STD
        ) {
            return HumanFaceValidationResult.LOW_CONTRAST
        }
        if (metrics.sharpnessScore < ENROLL_MIN_SHARPNESS) {
            return HumanFaceValidationResult.BLURRY
        }
        return HumanFaceValidationResult.VALID
    }

    fun evaluateFaceQualityForEnrollment(face: Face, bitmap: Bitmap): FrameQuality {
        return mapValidationToFrameQuality(evaluateHumanFaceForEnrollment(face, bitmap))
    }

    fun evaluateFaceQualityForUnlock(face: Face, imageWidth: Int, imageHeight: Int = imageWidth): FrameQuality {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val noseBase = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthPoint = resolveMouthPoint(face)

        val res = validateHumanFaceGeometry(
            boundingBox = face.boundingBox,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            leftEye = leftEye,
            rightEye = rightEye,
            noseBase = noseBase,
            mouthPoint = mouthPoint,
            headEulerAngleX = face.headEulerAngleX,
            headEulerAngleY = face.headEulerAngleY,
            headEulerAngleZ = face.headEulerAngleZ,
            leftEyeOpenProbability = face.leftEyeOpenProbability,
            rightEyeOpenProbability = face.rightEyeOpenProbability,
            minBoxRatio = 0.11f,
            strictEnrollment = false
        )
        return mapValidationToFrameQuality(res)
    }

    fun evaluateFaceQuality(face: Face, imageWidth: Int, imageHeight: Int = imageWidth): FrameQuality {
        return evaluateFaceQualityForUnlock(face, imageWidth, imageHeight)
    }

    private fun mapValidationToFrameQuality(result: HumanFaceValidationResult): FrameQuality {
        return when (result) {
            HumanFaceValidationResult.VALID -> FrameQuality.OK
            HumanFaceValidationResult.TOO_SMALL -> FrameQuality.TOO_SMALL
            HumanFaceValidationResult.NOT_CENTERED -> FrameQuality.NOT_CENTERED
            HumanFaceValidationResult.NOT_FRONTAL -> FrameQuality.NOT_FRONTAL
            HumanFaceValidationResult.EYES_CLOSED -> FrameQuality.EYES_CLOSED
            HumanFaceValidationResult.BLURRY -> FrameQuality.BLURRY
            HumanFaceValidationResult.LOW_CONTRAST -> FrameQuality.LOW_LIGHTING
            HumanFaceValidationResult.INVALID_PROPORTIONS,
            HumanFaceValidationResult.MISSING_FACIAL_FEATURES -> FrameQuality.NOT_A_HUMAN_FACE
        }
    }

    private fun resolveMouthPoint(face: Face): PointF? {
        face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position?.let { return it }
        val left = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val right = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
        return when {
            left != null && right != null -> PointF((left.x + right.x) / 2f, (left.y + right.y) / 2f)
            left != null -> left
            else -> right
        }
    }

    fun humanFaceFailureMessage(reason: HumanFaceValidationResult): String {
        return when (reason) {
            HumanFaceValidationResult.TOO_SMALL ->
                "Visage trop petit ou éloigné. Approchez votre visage face à l'objectif et réessayez."
            HumanFaceValidationResult.NOT_CENTERED ->
                "Visage mal cadré ou coupé. Centrez entièrement votre visage dans le cadre et réessayez."
            HumanFaceValidationResult.NOT_FRONTAL ->
                "Placez le visage bien de face devant la caméra et réessayez."
            HumanFaceValidationResult.EYES_CLOSED ->
                "Gardez les yeux bien ouverts et réessayez."
            HumanFaceValidationResult.BLURRY ->
                "Image trop floue : stabilisez le téléphone pour obtenir un portrait net et réessayez."
            HumanFaceValidationResult.LOW_CONTRAST ->
                "Éclairage insuffisant ou image trop sombre : placez-vous dans un endroit bien éclairé et réessayez."
            HumanFaceValidationResult.INVALID_PROPORTIONS,
            HumanFaceValidationResult.MISSING_FACIAL_FEATURES ->
                "Aucun visage humain complet détecté (yeux, nez et bouche doivent être bien visibles). Réessayez."
            HumanFaceValidationResult.VALID -> ""
        }
    }

    /**
     * Analyse une image fixe (photo galerie ou caméra) avec ML Kit en mode précis et vérifie
     * qu'un visage humain réel y est bien visible avant d'extraire le descripteur.
     */
    suspend fun detectHumanFaceAndExtractDescriptor(
        bitmap: Bitmap,
        strictEnrollment: Boolean = true
    ): FaceDetectionOutcome {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(if (strictEnrollment) 0.16f else 0.08f)
            .build()
        val detector = FaceDetection.getClient(options)

        return try {
            val faces = suspendCancellableCoroutine<List<Face>> { cont ->
                detector.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }

            when {
                faces.isEmpty() -> FaceDetectionOutcome.NoFaceDetected
                strictEnrollment && faces.size > 1 -> FaceDetectionOutcome.MultipleFacesDetected
                else -> {
                    val primaryFace = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                        ?: return FaceDetectionOutcome.NoFaceDetected

                    if (strictEnrollment) {
                        val check = evaluateHumanFaceForEnrollment(primaryFace, bitmap)
                        if (check != HumanFaceValidationResult.VALID) {
                            return FaceDetectionOutcome.InvalidHumanFace(check)
                        }
                    }

                    val descriptor = extractDescriptor(
                        bitmap = bitmap,
                        face = primaryFace,
                        requireEyeLandmarks = strictEnrollment,
                        minPatchNorm = if (strictEnrollment) MIN_FACE_PATCH_NORM_ENROLL else MIN_FACE_PATCH_NORM_UNLOCK
                    )
                    if (descriptor == null) {
                        FaceDetectionOutcome.InvalidHumanFace(HumanFaceValidationResult.LOW_CONTRAST)
                    } else {
                        FaceDetectionOutcome.Success(descriptor)
                    }
                }
            }
        } catch (e: Exception) {
            FaceDetectionOutcome.Error(e.message ?: "Erreur lors de l'analyse du visage")
        } finally {
            runCatching { detector.close() }
        }
    }

    /**
     * Extrait une signature faciale locale normalisée (patch aligné 16x16 + ratios géométriques)
     * totalement indépendante de la biométrie système du téléphone.
     */
    fun extractDescriptor(
        bitmap: Bitmap,
        face: Face,
        requireEyeLandmarks: Boolean = false,
        minPatchNorm: Float = if (requireEyeLandmarks) MIN_FACE_PATCH_NORM_ENROLL else MIN_FACE_PATCH_NORM_UNLOCK
    ): FloatArray? {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position

        if (requireEyeLandmarks && (leftEye == null || rightEye == null)) {
            return null
        }

        val alignedCrop = if (leftEye != null && rightEye != null) {
            cropAlignedFace(bitmap, leftEye.x, leftEye.y, rightEye.x, rightEye.y)
        } else {
            cropBoundingBoxFace(bitmap, face.boundingBox)
        } ?: return null

        val scaled = Bitmap.createScaledBitmap(alignedCrop, PATCH_SIZE, PATCH_SIZE, true)
        if (alignedCrop != bitmap) {
            alignedCrop.recycle()
        }

        val patchVector = FloatArray(PATCH_LEN)
        var sum = 0.0
        for (y in 0 until PATCH_SIZE) {
            for (x in 0 until PATCH_SIZE) {
                val px = scaled.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val lum = (0.299 * r + 0.587 * g + 0.114 * b).toFloat()
                patchVector[y * PATCH_SIZE + x] = lum
                sum += lum
            }
        }
        scaled.recycle()

        val mean = (sum / PATCH_LEN).toFloat()
        var normSq = 0.0
        for (i in 0 until PATCH_LEN) {
            val centered = patchVector[i] - mean
            patchVector[i] = centered
            normSq += centered * centered
        }
        val patchNorm = sqrt(normSq).toFloat()
        if (patchNorm < minPatchNorm) return null
        for (i in 0 until PATCH_LEN) {
            patchVector[i] /= patchNorm
        }

        val geoVector = extractGeometryRatios(face)
        val combined = FloatArray(TEMPLATE_LENGTH)
        patchVector.copyInto(combined, destinationOffset = 0)
        geoVector.copyInto(combined, destinationOffset = PATCH_LEN)
        return combined
    }

    private fun cropAlignedFace(
        source: Bitmap,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float
    ): Bitmap? {
        val (e1x, e1y, e2x, e2y) = if (lx <= rx) {
            floatArrayOf(lx, ly, rx, ry)
        } else {
            floatArrayOf(rx, ry, lx, ly)
        }

        val dx = e2x - e1x
        val dy = e2y - e1y
        val eyeDist = hypot(dx, dy)
        if (eyeDist < 12f) return null

        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val cx = (e1x + e2x) / 2f
        val cy = (e1y + e2y) / 2f

        val matrix = Matrix().apply {
            postRotate(-angleDeg, cx, cy)
        }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)

        val left = (cx - eyeDist * 1.05f).toInt().coerceIn(0, rotated.width - 2)
        val top = (cy - eyeDist * 0.45f).toInt().coerceIn(0, rotated.height - 2)
        val right = (cx + eyeDist * 1.05f).toInt().coerceIn(left + 1, rotated.width)
        val bottom = (cy + eyeDist * 1.45f).toInt().coerceIn(top + 1, rotated.height)

        val cropW = right - left
        val cropH = bottom - top
        if (cropW < 12 || cropH < 12) {
            if (rotated != source) rotated.recycle()
            return null
        }
        val cropped = Bitmap.createBitmap(rotated, left, top, cropW, cropH)
        if (rotated != source && rotated != cropped) {
            rotated.recycle()
        }
        return cropped
    }

    private fun cropBoundingBoxFace(source: Bitmap, box: Rect): Bitmap? {
        val marginX = (box.width() * 0.14f).toInt()
        val marginTop = (box.height() * 0.18f).toInt()
        val marginBottom = (box.height() * 0.10f).toInt()
        val left = max(0, box.left + marginX)
        val top = max(0, box.top + marginTop)
        val right = min(source.width, box.right - marginX)
        val bottom = min(source.height, box.bottom - marginBottom)
        val w = right - left
        val h = bottom - top
        if (w < 12 || h < 12) return null
        return Bitmap.createBitmap(source, left, top, w, h)
    }

    private fun extractGeometryRatios(face: Face): FloatArray {
        val geo = FloatArray(GEO_LEN)
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
        val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
        val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
        val mouthBottom = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
        val leftCheek = face.getLandmark(FaceLandmark.LEFT_CHEEK)?.position
        val rightCheek = face.getLandmark(FaceLandmark.RIGHT_CHEEK)?.position

        if (leftEye == null || rightEye == null) return geo
        val eyeDist = hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y)
        if (eyeDist < 1f) return geo

        val eyeMidX = (leftEye.x + rightEye.x) / 2f
        val eyeMidY = (leftEye.y + rightEye.y) / 2f

        if (nose != null) {
            geo[0] = hypot(nose.x - eyeMidX, nose.y - eyeMidY) / eyeDist
            geo[1] = hypot(nose.x - leftEye.x, nose.y - leftEye.y) / eyeDist
            geo[2] = hypot(nose.x - rightEye.x, nose.y - rightEye.y) / eyeDist
        }
        if (mouthBottom != null) {
            geo[3] = hypot(mouthBottom.x - eyeMidX, mouthBottom.y - eyeMidY) / eyeDist
            if (nose != null) {
                geo[4] = hypot(mouthBottom.x - nose.x, mouthBottom.y - nose.y) / eyeDist
            }
        }
        if (mouthLeft != null && mouthRight != null) {
            geo[5] = hypot(mouthRight.x - mouthLeft.x, mouthRight.y - mouthLeft.y) / eyeDist
            geo[6] = hypot(mouthLeft.x - leftEye.x, mouthLeft.y - leftEye.y) / eyeDist
            geo[7] = hypot(mouthRight.x - rightEye.x, mouthRight.y - rightEye.y) / eyeDist
        }
        if (leftCheek != null && rightCheek != null) {
            geo[8] = hypot(rightCheek.x - leftCheek.x, rightCheek.y - leftCheek.y) / eyeDist
        }
        val box = face.boundingBox
        geo[9] = if (box.height() > 0) box.width().toFloat() / box.height().toFloat() else 0f

        return normalizeSlice(geo, 0, GEO_LEN)
    }

    private fun normalizeSlice(arr: FloatArray, start: Int, len: Int): FloatArray {
        var sq = 0.0
        for (i in start until (start + len)) {
            sq += arr[i] * arr[i]
        }
        val norm = sqrt(sq).toFloat()
        if (norm > 1e-4f) {
            for (i in start until (start + len)) {
                arr[i] /= norm
            }
        }
        return arr
    }

    fun averageTemplates(samples: List<FloatArray>): FloatArray? {
        if (samples.isEmpty()) return null
        val avg = FloatArray(TEMPLATE_LENGTH)
        val count = samples.size.toFloat()
        samples.forEach { sample ->
            if (sample.size == TEMPLATE_LENGTH) {
                for (i in 0 until TEMPLATE_LENGTH) {
                    avg[i] += sample[i] / count
                }
            }
        }
        normalizeSlice(avg, 0, PATCH_LEN)
        normalizeSlice(avg, PATCH_LEN, GEO_LEN)
        return avg
    }

    fun similarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != TEMPLATE_LENGTH || b.size != TEMPLATE_LENGTH) return 0f

        var patchDot = 0f
        for (i in 0 until PATCH_LEN) {
            patchDot += a[i] * b[i]
        }

        var geoDot = 0f
        var geoNormA = 0f
        var geoNormB = 0f
        for (i in PATCH_LEN until TEMPLATE_LENGTH) {
            geoDot += a[i] * b[i]
            geoNormA += a[i] * a[i]
            geoNormB += b[i] * b[i]
        }

        return if (geoNormA > 1e-4f && geoNormB > 1e-4f) {
            (0.58f * patchDot + 0.42f * geoDot).coerceIn(-1f, 1f)
        } else {
            patchDot.coerceIn(-1f, 1f)
        }
    }

    fun serializeTemplate(template: FloatArray): String {
        return template.joinToString(separator = ",")
    }

    fun deserializeTemplate(serialized: String): FloatArray? {
        if (serialized.isBlank()) return null
        val parts = serialized.split(",")
        if (parts.size != TEMPLATE_LENGTH) return null
        val result = FloatArray(TEMPLATE_LENGTH)
        for (i in parts.indices) {
            val v = parts[i].toFloatOrNull() ?: return null
            result[i] = v
        }
        return result
    }
}
