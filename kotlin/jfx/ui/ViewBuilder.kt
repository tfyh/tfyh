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

import javafx.application.Platform
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.layout.Pane
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.StageStyle
import javafx.util.Builder
import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.Logger
import org.tfyh.data.Config
import org.tfyh.jfx.design.AppColours

/**
 * The ViewBuilder represents the screen in three layers: the main, the modal, and the dialogue. The
 * Application will use the main to display any information, the modal to entered data in forms
 * and the dialogue to call for user action e.g. in case of errors. The layout of the main is build
 * using Sectors hierarchically.
 */
class ViewBuilder private constructor(): Builder<Pane?>, EventHandlerIF {

    /**
     * @param sizing the sizing constraints to apply to compute the stage size
     * @param insets the insets (inner margin) to use for the content
     * @param runLater set true if showing the stage may be called by a non UI thread
     */
    enum class StageType(val sizing: Array<Float>, val insets: Insets, val runLater: Boolean) {
        // classes are ordered in a "z-level"-order, i.e. from closest to farthest from the primary stage
        SPLASH (fullSizing, dialogInsets, true),
        LOGIN_PROMPT (promptSizing, dialogInsets, true),
        FORM (modalSizing, modalInsets, false),
        STATISTICS (modalSizing, modalInsets, false),
        LISTS (modalSizing, modalInsets, false),
        MESSAGE (dialogSizing, dialogInsets, true),
        SUGGEST_TEXT (promptSizing, dialogInsets, false);

        fun initStage(stage: Stage) {
            stage.initModality(Modality.APPLICATION_MODAL)
            stage.initOwner(null)
            val dimensions = singleton().getStageDimensions(this)
            stage.minWidth = dimensions.widthPx.toDouble()
            stage.minHeight = dimensions.heightPx.toDouble()
        }
    }

    companion object {

        val promptSizing = arrayOf(0.5F, 0.5F, 0.5F)
        val dialogSizing = arrayOf(0.8F, 0.7F, 0.6F)
        val modalSizing = arrayOf(0.9F, 0.8F, 0.7F)
        val fullSizing = arrayOf(1.0F, 1.0F, 1.0F)

        val dialogInsets = Insets(30.0)
        val modalInsets = Insets(20.0)

        var fontZoom: Float = 1.0F

        private val instance = ViewBuilder()
        fun singleton() = instance

    }

    data class Dimensions(var widthPx: Int, var heightPx: Int) {
        fun isPortrait() = widthPx < heightPx
    }

    private lateinit var uiProviderFactory: UIProviderFactoryIF
    private var widthPx: Int = 400
    private var heightPx: Int = 400
    internal val logger = Logger.singleton()

    private var layoutRoot: Sector? = null

    private var splashStage: Stage = Stage().apply {
        isResizable = false
        initStyle(StageStyle.UNDECORATED)
    }
    private var loginStage: Stage = Stage().apply { isResizable = false }
    private var formStage: Stage = Stage().apply { isResizable = true }
    private var statisticsStage: Stage = Stage().apply { isResizable = false }
    private var messageStage: Stage = Stage().apply { isResizable = false }
    private var suggestTextStage: Stage = Stage().apply { isResizable = true }

    /**
     * Bringing the modal back to front in stagesToFron() does remove the selection popup of autocompletion fields.
     * Set modalPopupActive to true to disable the modal's toFront() call
     */
    var modalPopupActive = false
    lateinit var primaryStage : Stage

    fun init(uiProviderFactory: UIProviderFactoryIF, primaryStage: Stage, width: Int, height: Int) {
        this.uiProviderFactory = uiProviderFactory
        this.primaryStage = primaryStage
        StageType.LOGIN_PROMPT.initStage(loginStage)
        StageType.FORM.initStage(formStage)
        StageType.STATISTICS.initStage(statisticsStage)
        StageType.MESSAGE.initStage(messageStage)
        StageType.SUGGEST_TEXT.initStage(suggestTextStage)
        this.widthPx = width
        this.heightPx = height
    }

    /**
     * Get the preferred dimensions of a modal stage depending on the type's sizing constraints and the screen width.
     */
    fun getStageDimensions(type: StageType): Dimensions {
        val sizing = type.sizing
        return Dimensions(
            if (widthPx < 500) (widthPx * sizing[0]).toInt()
            else if (widthPx < 1200) (widthPx * sizing[1]).toInt()
            else (1200 * sizing[1]).toInt(),
            if (heightPx < 500) (heightPx * sizing[0]).toInt()
            else if (heightPx < 1200) (heightPx * sizing[1]).toInt()
            else if (heightPx < 1800) (heightPx * sizing[2]).toInt()
            else (1800 * sizing[2]).toInt()
        )
    }

    /**
     * @return the result of (width / height < 0.8) for the screen
     */
    fun isPortraitScreen() = ((widthPx.toDouble() / heightPx) < 0.8)

    /**
     * Print the hierarchy of the content pane to the console
     * For debugging purposes.
     */
    private fun printViewHierarchy(content: Pane, indent: String = "-> ") {
        println("$indent$content")
        val childIndent = "$indent  "
        for (childContent in content.children)
            if (childContent is Pane)
                printViewHierarchy(childContent, childIndent)
            else
                println("$indent$childContent @ ${childContent.scene}")
    }

    /**
     * Get an application stage
     * @param type the type of the modal stage to use. relevant for the sizing
     */
    fun stage(type: StageType) = when (type) {
        StageType.SPLASH -> splashStage
        StageType.LOGIN_PROMPT -> loginStage
        StageType.FORM -> formStage
        StageType.LISTS,
        StageType.STATISTICS -> statisticsStage
        StageType.MESSAGE -> messageStage
        StageType.SUGGEST_TEXT -> suggestTextStage
    }

    /**
     * Show an application stage
     * @param type the type of the modal stage to use. relevant for the sizing
     * @param content the content to be shown
     */
    fun show(type: StageType, content: Pane) {
        val stage = stage(type)
        // add the content
        stage.scene = Scene(content.apply {
            padding = type.insets
            if (Config.singleton().debug)
                border = AppColours.borderTest()
        })
        // show the modal stage
        try {
            if ((type.runLater))
                Platform.runLater { stage.show() }
            else
                stage.show()
        } catch (_: IllegalStateException) {
            logger.warning("ViewBuilder.show()", "Failed to show $type")
        }
    }

    /**
     * Hide the modal. Must be invoked from the UI Thread.
     */
    fun hideLogin() {
        loginStage.hide()
    }
        /**
     * Hide the modal. Must be invoked from the UI Thread.
     */
    fun hide(type: StageType) {
        if (type == StageType.FORM) modalPopupActive = false
        try {
            when (type) {
                StageType.SPLASH -> splashStage.hide()
                StageType.LOGIN_PROMPT -> loginStage.hide()
                StageType.FORM -> formStage.hide()
                StageType.STATISTICS,
                StageType.LISTS -> statisticsStage.hide()
                StageType.MESSAGE -> messageStage.hide()
                StageType.SUGGEST_TEXT -> suggestTextStage.hide()
            }
        } catch (_: IllegalStateException) {
            logger.warning("ViewBuilder.hide()", "Failed to show $type")
        }
    }

    override fun build(): Pane {
        // the main will always show up in the background
        val config = Config.singleton()
        val layoutName =
            if (isPortraitScreen())
                config.getItem(".ui.profiles.dilbo.portrait").valueCsv()
            else
                config.getItem(".ui.profiles.dilbo.landscape").valueCsv()
        val uiItem = config.getItem(".ui.layouts.$layoutName")
        try {
            val layoutRoot = Sector(uiItem, uiProviderFactory, null)
            layoutRoot.setDimensions(widthPx, heightPx)
            this.layoutRoot = layoutRoot
        } catch (e: Exception) {
            logger.warning("ViewBuilder.build()", "exception raised $e, ${e.printStackTrace()}")
        }
        val main = layoutRoot?.build() ?: Pane()
        // for debugging purposes only
        // printViewHierarchy(main)
        return main
    }

    /**
     * The ViewBuilder propagates the event to all UI providers through the sector hierarchy.
     */
    override fun handleEvent(event: Event): Boolean {
        return layoutRoot?.handleEvent(event) ?: false
    }

}
