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

import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.text.Font
import org.tfyh.control.EventQueue
import org.tfyh.control.EventType
import org.tfyh.data.Config
import org.tfyh.data.Item
import org.tfyh.jfx.design.AppColours
import org.tfyh.jfx.design.AppFonts

class AppLabel(text: String, val item: Item, font: Font = AppFonts.p, textColor: Color? = null): Pane() {

    val label = StyledText.toAnnotatedString(text, font, textColor)

    init {
        if (Config.singleton().debug)
            label.border = AppColours.borderTest()
        label.onMouseClicked = { e ->
            if (e.isAltDown && e.isShiftDown)
                EventQueue.append(type = EventType.UI_EVENT, name = "suggestText", sourceItem = item)
        }
    }

}

fun appLabel(contents: String, item: Item, font: Font = AppFonts.p, textColor: Color? = null)
        = AppLabel(contents, item, font, textColor).label
