package com.intellij.advancedExpressionFolding

import com.intellij.advancedExpressionFolding.settings.AdvancedExpressionFoldingSettings
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorKind
import com.intellij.openapi.editor.FoldRegion
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.editor.ex.FoldingModelEx
import com.intellij.openapi.util.Key
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiJavaFile
import com.intellij.util.concurrency.AppExecutorUtil

/**
 * Folds both sides of a diff, which IntelliJ never asks the folding builders about.
 *
 * Only folds within one line are applied: a fold spanning lines would shorten one side and break the
 * line-by-line alignment of the two sides.
 */
class DiffEditorFoldingListener : EditorFactoryListener {

    override fun editorCreated(event: EditorFactoryEvent) {
        val editor = event.editor
        val project = editor.project ?: return
        if (editor.editorKind != EditorKind.DIFF || !AdvancedExpressionFoldingSettings.getInstance().state.diffEditorFolding) {
            return
        }
        ReadAction.nonBlocking<List<FoldingDescriptor>> {
            val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.document) as? PsiJavaFile
            psiFile?.let { diffFolds(it, editor.document) }.orEmpty()
        }
            .inSmartMode(project)
            .expireWhen(editor::isDisposed)
            // a diff may sit in a modal dialog
            .finishOnUiThread(ModalityState.any()) { descriptors -> applyCollapsed(editor, descriptors) }
            .submit(AppExecutorUtil.getAppExecutorService())
    }

    companion object {

        fun diffFolds(psiFile: PsiJavaFile, document: Document): List<FoldingDescriptor> {
            val descriptors = AdvancedExpressionFoldingBuilder().buildFoldRegions(psiFile, document, false)
            val groupsSpanningLines = descriptors
                .filterNot { descriptor -> descriptor.staysOnOneLine(document) }
                .mapNotNull(FoldingDescriptor::getGroup)
                .toSet()
            return descriptors.filter { descriptor ->
                descriptor.staysOnOneLine(document) && descriptor.group !in groupsSpanningLines
            }
        }

        fun applyCollapsed(editor: Editor, descriptors: List<FoldingDescriptor>) {
            if (editor.isDisposed) {
                return
            }
            val foldingModel = editor.foldingModel as? FoldingModelEx ?: return
            foldingModel.runBatchFoldingOperation {
                descriptors.forEach { descriptor ->
                    // null when it partly overlaps the diff's own fold of unchanged lines
                    foldingModel.createFoldRegion(
                        descriptor.range.startOffset,
                        descriptor.range.endOffset,
                        descriptor.placeholderText ?: return@forEach,
                        descriptor.group,
                        descriptor.isNonExpandable
                    )?.let { region ->
                        region.putUserData(DIFF_FOLD, true)
                        region.isExpanded = false
                    }
                }
            }
        }

        /** The folds this listener added; the diff's own folds of unchanged lines are left out. */
        fun diffFoldRegions(editor: Editor): List<FoldRegion> =
            editor.foldingModel.allFoldRegions.filter { region -> region.getUserData(DIFF_FOLD) == true }

        private val DIFF_FOLD = Key.create<Boolean>("advancedExpressionFolding.diffFold")

        private fun FoldingDescriptor.staysOnOneLine(document: Document): Boolean =
            document.getLineNumber(range.startOffset) == document.getLineNumber(range.endOffset) &&
                placeholderText?.contains('\n') != true
    }
}
