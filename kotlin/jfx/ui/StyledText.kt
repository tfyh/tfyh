/**
 * tools-for-your-hobby
 * https://www.tfyh.org
 * Copyright  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

package org.tfyh.jfx.ui

import javafx.scene.paint.Color
import javafx.scene.text.Font
import javafx.scene.text.Text
import javafx.scene.text.TextFlow
import org.tfyh.data.Config
import org.tfyh.jfx.design.AppFonts

/**
 * Translates the shortcut text styles ~* ~_ ~/ to bold, underline and italic as well as ~\ to the new line character.
 * @param text the text with style tags to transform to a TextFlow of styled Text snippets
 * @param size the size of the styled text. If the size is AppFonts.p.size (default) styling applies. If it is
 * different the font matching the size is used for the entire text and styling is ignored
 * @param textColor the colour of all styled Text snippets. Set null to use the default colour.
 */
class StyledText private constructor(text: String, val size: Double = AppFonts.p.size, textColor: Color? = null): TextFlow() {

    companion object {

        /**
         * Parse the template on formatting: ~* = &lt;b&gt;; *~ = &lt;/b&gt;; ~_ =
         * &lt;u&gt;; _~ = &lt;/u&gt;; ~/ = &lt;i&gt;; /~ = &lt;/i&gt;; ~\ =
         * &lt;br&gt;;
         */
        private val pFonts: Map<String, Font> = mapOf(
            "~*" to AppFonts.b,
            "~_" to AppFonts.p,
            "~/" to AppFonts.i
        )

        private fun sizedFont(size: Double) = when (size) {
            AppFonts.h1.size -> AppFonts.h1
            AppFonts.h2.size -> AppFonts.h2
            AppFonts.h3.size -> AppFonts.h3
            AppFonts.btn.size -> AppFonts.btn
            AppFonts.small.size -> AppFonts.small
            else -> AppFonts.p
        }

        private var remainder = ""
        private var nextOpener = ""

        /**
         * Transform the next snippet from the styled text String to a styled Text and add it to the styledSnippets in
         * normal mode or the plain text (in upper case for ~**~ styling) to the styledSnippetsSimple in simple mode.
         * @param simple set true for simple mode (faster)
         * @param styledSnippets the array for the styled Text snippets produced in not simple mode
         * @param styledSnippetsSimple the plain text String without the styling tags, ~**~-styled text will be
         * UPPERCASE in simple mode
         * @param size if the size is not the AppFonts.p size, bold and italic styling will not apply. Instead, the fonts
         * will be h1-h3, small and btn according to the selected size. Underlining applies
         */
        private fun nextSnippet(simple: Boolean, styledSnippets: MutableList<Text>, styledSnippetsSimple: StringBuilder,
                                size: Double) {
            nextOpener = ""
            val pSized = (size == AppFonts.p.size)
            var nextOpenerPosition = Int.MAX_VALUE
            for (opener in pFonts.keys) {
                if (remainder.contains(opener) && (remainder.indexOf(opener) < nextOpenerPosition)) {
                    nextOpener = opener
                    nextOpenerPosition = remainder.indexOf(opener)
                }
            }
            if (nextOpener.isNotEmpty()) {
                if (nextOpenerPosition > 0) {
                    val snippetText = remainder.substring(0, nextOpenerPosition)
                    if (simple)
                        styledSnippetsSimple.append(snippetText)
                    else
                        styledSnippets.add(Text(snippetText).apply {
                            font = if (pSized) AppFonts.p else sizedFont(size)
                        })
                }
                remainder = remainder.substring(nextOpenerPosition + 2)
                val closer = nextOpener.substring(1) + "~"
                val spanText =
                    if (remainder.indexOf(closer) < 0) remainder
                    else remainder.substring(0, remainder.indexOf(closer))
                if (simple)
                    styledSnippetsSimple.append(if (nextOpener == "~*") spanText.uppercase() else spanText)
                else {
                    val spanFont = if (pSized) pFonts[nextOpener]
                                   else sizedFont(size)
                    if (spanFont != null) {
                        val styledSnippet = Text(spanText)
                        styledSnippet.font = spanFont
                        if (nextOpener == "~_") styledSnippet.isUnderline = true
                        styledSnippets.add(styledSnippet)
                        styledSnippetsSimple.append(if (nextOpener == "~*") spanText.uppercase() else spanText)
                    }
                }
                remainder = if (remainder.length > (spanText.length + 2))
                    remainder.substring(spanText.length + 2)
                else ""
            }
        }

        /**
         * Transform the styled text to a set of single style text fragments which will build the TextFlow
         */
        private fun toStyledSnippets(text: String, size: Double, textColor: Color?): MutableList<Text> {
            val simple = (Config.singleton().uiComplexity == 1)
            val styledSnippets: MutableList<Text> = mutableListOf()
            val styledSnippetsSimple = StringBuilder()
            remainder = text.replace("~\\", "\n")
            nextOpener = "?"
            while (nextOpener.isNotEmpty() && remainder.isNotEmpty())
                nextSnippet(simple, styledSnippets, styledSnippetsSimple, size)
            if (remainder.isNotEmpty()) {
                if (simple)
                    styledSnippetsSimple.append(remainder)
                else
                    styledSnippets.add(Text(remainder).apply {
                        font = if (size == AppFonts.p.size) pFonts[nextOpener]
                        else sizedFont(size)
                        if (textColor != null) fill = textColor
                    })
            }
            if (simple)
                styledSnippets.add(Text(styledSnippetsSimple.toString()).apply {
                    font = Font.font(size)
                    if (textColor != null) fill = textColor
                })
            return styledSnippets
        }

        /**
         * Get a styled text depending on the text inline ~-type styles. In case of performance issues set simple to true
         * to only get the standard text back, *-ticked in upper case.
         */
        fun toStyled(text: String, size: Double = AppFonts.p.size, textColor: Color? = null) =
            StyledText(text, size, textColor)

    }

    private fun build(text: String, size: Double, textColor: Color? = null) {
        val styledSnippets = toStyledSnippets(text, size, textColor)
        val styledTexts = styledSnippets.map { it }.toTypedArray()
        for (styledText in styledTexts)
            children.add(styledText)
    }

    fun update(newText: String, newColor: Color? = null) {
        children.clear()
        build(newText, size, newColor)
    }

    init {
        build(text, size, textColor)
    }

}