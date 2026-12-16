package com.intellij.advancedExpressionFolding.unit

import com.intellij.advancedExpressionFolding.DiffEditorFoldingListener
import com.intellij.advancedExpressionFolding.action.DiffFoldingToggleAction
import com.intellij.advancedExpressionFolding.folding.BaseTest
import com.intellij.advancedExpressionFolding.folding.util.TestDynamicDataProvider
import com.intellij.advancedExpressionFolding.processor.methodcall.MethodCallFactory
import com.intellij.diff.EditorDiffViewer
import com.intellij.diff.FrameDiffTool
import com.intellij.diff.tools.util.DiffDataKeys
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.EditorKind
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.PsiManager
import com.intellij.testFramework.LightVirtualFile
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.runInEdtAndWait
import com.intellij.openapi.application.impl.NonBlockingReadActionImpl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import javax.swing.JPanel

class DiffEditorFoldingTest : BaseTest() {

    @Test
    fun diffFolds_groupSpanningLines_skippedWhole() {
        // GIVEN - a revision with a single-line map read and a set literal spread over lines
        assignState(state::getExpressionsCollapse, state::diffEditorFolding)
        MethodCallFactory.initialize(TestDynamicDataProvider())
        val revision = revisionDocument()

        // WHEN - the folds for a diff side are computed
        val foldedTexts = ReadAction.compute<List<String>, RuntimeException> {
            DiffEditorFoldingListener.diffFolds(revision.psiFile, revision.document)
                .map { descriptor -> descriptor.range.substring(revision.document.text) }
        }

        // THEN - the map read folds, nothing of the set literal does
        assertTrue(".get(" in foldedTexts) { foldedTexts.toString() }
        assertTrue(foldedTexts.none { foldedText -> "HashSet" in foldedText || "add(" in foldedText }) {
            foldedTexts.toString()
        }
    }

    @Test
    fun diffEditorCreated_javaRevision_singleLineFoldsCollapsed() {
        // GIVEN - the option is on and a diff side shows an older revision of a Java file
        assignState(state::getExpressionsCollapse, state::diffEditorFolding)
        MethodCallFactory.initialize(TestDynamicDataProvider())
        val revision = revisionDocument()

        runInEdtAndWait {
            // WHEN - the diff viewer creates its editor for that side
            val editor = EditorFactory.getInstance().createViewer(revision.document, fixture.project, EditorKind.DIFF)
            try {
                NonBlockingReadActionImpl.waitForAsyncTaskCompletion()
                PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()

                // THEN - the map read is shown as `map["two"]`
                assertEquals(
                    listOf(".get(" to "[", ")" to "]"),
                    collapsedFolds(editor).filter { (foldedText, _) -> foldedText == ".get(" || foldedText == ")" }
                )
            } finally {
                EditorFactory.getInstance().releaseEditor(editor)
            }
        }
    }

    @Test
    fun diffToolbarSwitch_foldedDiff_showsCodeAsWritten() {
        // GIVEN - a diff side whose folds were collapsed when it opened
        assignState(state::getExpressionsCollapse, state::diffEditorFolding)
        MethodCallFactory.initialize(TestDynamicDataProvider())
        val revision = revisionDocument()

        runInEdtAndWait {
            val editor = EditorFactory.getInstance().createViewer(revision.document, fixture.project, EditorKind.DIFF)
            try {
                NonBlockingReadActionImpl.waitForAsyncTaskCompletion()
                PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()

                // WHEN - the toolbar switch of that diff is clicked
                DiffFoldingToggleAction().actionPerformed(diffToolbarEvent(editor))

                // THEN - every fold the plugin added is expanded
                assertTrue(DiffEditorFoldingListener.diffFoldRegions(editor).isNotEmpty())
                assertEquals(emptyList<Pair<String, String>>(), collapsedFolds(editor))
            } finally {
                EditorFactory.getInstance().releaseEditor(editor)
            }
        }
    }

    private fun diffToolbarEvent(editor: Editor) = TestActionEvent.createTestEvent(
        SimpleDataContext.getSimpleContext(DiffDataKeys.DIFF_VIEWER, SingleEditorDiffViewer(editor))
    )

    private class SingleEditorDiffViewer(private val editor: Editor) : EditorDiffViewer {
        override fun getEditors(): List<Editor> = listOf(editor)
        override fun getComponent() = JPanel()
        override fun getPreferredFocusedComponent() = null
        override fun init() = FrameDiffTool.ToolbarComponents()
        override fun dispose() = Unit
    }

    private fun revisionDocument(): Revision {
        val file = LightVirtualFile("Sample.java", JavaFileType.INSTANCE, SAMPLE)
        return ReadAction.compute<Revision, RuntimeException> {
            Revision(
                FileDocumentManager.getInstance().getDocument(file)!!,
                PsiManager.getInstance(fixture.project).findFile(file) as PsiJavaFile
            )
        }
    }

    private fun collapsedFolds(editor: Editor): List<Pair<String, String>> =
        editor.foldingModel.allFoldRegions
            .filterNot { region -> region.isExpanded }
            .map { region -> editor.document.getText(region.textRange) to region.placeholderText }

    private data class Revision(val document: Document, val psiFile: PsiJavaFile)

    private companion object {
        val SAMPLE = """
            import java.util.*;

            public class Sample {
                void print(Map<String, Integer> map) {
                    System.out.println(map.get("two"));
                    Set<String> set = new HashSet<String>() {{
                        add("one");
                        add("two");
                    }};
                }
            }
        """.trimIndent()
    }
}
