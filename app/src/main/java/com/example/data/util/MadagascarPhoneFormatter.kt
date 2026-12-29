package com.example.data.util

object MadagascarPhoneFormatter {

    private const val COUNTRY_PREFIX = "+261"

    /**
     * Formate automatiquement un numéro saisi selon le format officiel à Madagascar :
     * +261 XX XX XXX XX (ex: +261 38 70 233 67, +261 34 12 345 67, +261 32 12 345 67, +261 33 12 345 67)
     */
    fun formatPhoneInput(rawInput: String, previousFormatted: String = ""): String {
        if (rawInput.isEmpty()) return ""

        val digits = rawInput.filter { it.isDigit() }

        // Si l'utilisateur vient d'effacer le dernier chiffre national après "+261 "
        if (rawInput.length < previousFormatted.length &&
            previousFormatted.startsWith(COUNTRY_PREFIX) &&
            (digits == "261" || digits == "26" || digits == "2" || digits.isEmpty())
        ) {
            return ""
        }

        if (digits.isEmpty()) {
            return if (rawInput.trim() == "+") "$COUNTRY_PREFIX " else ""
        }

        // Si l'utilisateur commence par saisir "0" (format local 038...)
        if (digits == "0" && rawInput.length >= previousFormatted.length) {
            return "$COUNTRY_PREFIX "
        }

        val nationalDigits = when {
            digits.startsWith("261") -> digits.drop(3).take(9)
            digits.startsWith("0") -> digits.drop(1).take(9)
            else -> digits.take(9)
        }

        if (nationalDigits.isEmpty()) {
            return if (rawInput.startsWith(COUNTRY_PREFIX)) "$COUNTRY_PREFIX " else ""
        }

        val formattedBody = buildString {
            nationalDigits.forEachIndexed { index, c ->
                if (index == 2 || index == 4 || index == 7) {
                    append(' ')
                }
                append(c)
            }
        }

        return "$COUNTRY_PREFIX $formattedBody"
    }

    /**
     * Extrait les 9 chiffres nationaux après +261 (ou 0 initial).
     */
    fun extractNationalDigits(input: String): String {
        val digits = input.filter { it.isDigit() }
        return when {
            digits.startsWith("261") -> digits.drop(3).take(9)
            digits.startsWith("0") -> digits.drop(1).take(9)
            else -> digits.take(9)
        }
    }

    /**
     * Identifie l'opérateur officiel à Madagascar selon le préfixe à 2 chiffres.
     */
    fun detectOperator(input: String): String? {
        val national = extractNationalDigits(input)
        if (national.length < 2) return null
        return when (national.take(2)) {
            "34", "38" -> "Yas"
            "32", "37" -> "Orange"
            "33" -> "Airtel"
            "20" -> "Fixe"
            "39" -> "Blueline"
            else -> null
        }
    }

    fun isCompleteMalagasyNumber(input: String): Boolean {
        return extractNationalDigits(input).length == 9
    }
}
