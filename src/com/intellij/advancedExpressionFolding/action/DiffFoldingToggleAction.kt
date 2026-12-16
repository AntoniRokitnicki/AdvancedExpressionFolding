package com.intellij.advancedExpressionFolding.action

import com.intellij.advancedExpressionFolding.DiffEditorFoldingListener
import com.intellij.diff.EditorDiffViewer
import com.intellij.diff.tools.util.DiffDataKeys
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.IconLoader

/**
 * Diff toolbar switch between the folded code and the code as written. Its icon shows the current state,
 * a click flips it; the diff's own folds of unchanged lines are never touched.
 */
class DiffFoldingToggleAction : AnAction(), DumbAware {

    override fun update(e: AnActionEvent) {
        val regions = diffEditors(e).flatMap(DiffEditorFoldingListener::diffFoldRegions)
        e.presentation.isEnabledAndVisible = regions.isNotEmpty()
        e.presentation.icon = if (regions.any { region -> !region.isExpanded }) FOLDED_ICON else UNFOLDED_ICON
    }

    override fun actionPerformed(e: AnActionEvent) {
        val editors = diffEditors(e)
        val expand = editors.flatMap(DiffEditorFoldingListener::diffFoldRegions).any { region -> !region.isExpanded }
        editors.forEach { editor ->
            editor.foldingModel.runBatchFoldingOperation {
                DiffEditorFoldingListener.diffFoldRegions(editor).forEach { region -> region.isExpanded = expand }
            }
        }
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    private fun diffEditors(e: AnActionEvent) =
        (e.getData(DiffDataKeys.DIFF_VIEWER) as? EditorDiffViewer)?.editors.orEmpty()

    private companion object {
        val FOLDED_ICON = IconLoader.getIcon("/icons/diffFolded.svg", DiffFoldingToggleAction::class.java)
        val UNFOLDED_ICON = IconLoader.getIcon("/icons/diffUnfolded.svg", DiffFoldingToggleAction::class.java)
    }
}
