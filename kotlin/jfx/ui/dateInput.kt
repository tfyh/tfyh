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

import javafx.scene.control.DatePicker
import javafx.scene.control.TextField
import javafx.scene.layout.HBox
import org.tfyh.data.Config
import org.tfyh.data.Formatter
import org.tfyh.data.NoZoneDateTime
import org.tfyh.data.ParserName
import org.tfyh.jfx.design.AppFonts

/**
 * In order to be able to use the standard DateTimePicker, the date-time-value is a localDateTime instead of the
 * NoZoneDateTime used in the tfyh-package.
 */
class DateInput(formField: FormField): HBox() {

    val presetLocalDate = Formatter.format(NoZoneDateTime(formField.preset),
        ParserName.DATE, Config.singleton().language())

    val isImmutable = ((formField.modifierChar == "!") || formField.modifierChar == "~")
    val dateInput = DatePicker()
    val dateInputTextField: TextField = if (isImmutable) TextField() else dateInput.editor

    init {
        if (formField.preset == "")
            formField.presetWithString(NoZoneDateTime.nowAsString().substring(0,10))
        formField.initialiseTextInputControl(dateInputTextField)
        dateInputTextField.text = presetLocalDate
        dateInput.onAction = {
            formField.entered.value = dateInputString()
        }
        dateInput.focusedProperty().addListener { _, _, focused ->
            if (!focused)
                formField.entered.value = dateInputString()
        }
        this.children.add(AppLabel(formField.label, formField.item, AppFonts.small.size))
        this.children.add(dateInput)
    }

    fun dateInputString() =
        dateInput.value?.toString() ?: presetLocalDate
}
