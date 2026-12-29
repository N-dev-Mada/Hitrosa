package com.example.data.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.util.Locale

object ClientTextFormatter {

    private val locale: Locale = Locale.FRANCE

    /**
     * Formate un nom de famille tout en MAJUSCULES.
     */
    fun formatNom(input: String): String = input.uppercase(locale)

    /**
     * Formate chaque prénom avec la première lettre en majuscule suivie de minuscules.
     * Gère les séparateurs courants (espaces, tirets, apostrophes) tout en préservant
     * la ponctuation et les espaces saisis en cours de frappe.
     */
    fun formatPrenoms(input: String): String {
        if (input.isEmpty()) return input
        val out = StringBuilder(input.length)
        var capitalizeNext = true
        for (ch in input) {
            if (ch.isLetter()) {
                val piece = if (capitalizeNext) {
                    ch.toString().uppercase(locale)
                } else {
                    ch.toString().lowercase(locale)
                }
                out.append(piece)
                capitalizeNext = false
            } else {
                out.append(ch)
                if (ch.isWhitespace() || ch == '-' || ch == '\'') {
                    capitalizeNext = true
                }
            }
        }
        return out.toString()
    }

    /**
     * Formate une adresse avec la même règle que les prénoms :
     * chaque mot commence par une majuscule suivie de minuscules (ex. « Lot Iv 45 Antananarivo »).
     */
    fun formatAdresse(input: String): String = formatPrenoms(input)

    /**
     * Applique un formateur sur un TextFieldValue en préservant exactement la position
     * du curseur et la sélection courante.
     */
    fun applyFormatted(
        incoming: TextFieldValue,
        formatter: (String) -> String
    ): TextFieldValue {
        val formatted = formatter(incoming.text)
        val start = incoming.selection.start.coerceIn(0, formatted.length)
        val end = incoming.selection.end.coerceIn(0, formatted.length)
        val composition = if (formatted.length == incoming.text.length) {
            incoming.composition?.let {
                TextRange(
                    it.start.coerceIn(0, formatted.length),
                    it.end.coerceIn(0, formatted.length)
                )
            }
        } else {
            null
        }
        return incoming.copy(
            text = formatted,
            selection = TextRange(start, end),
            composition = composition
        )
    }
}
