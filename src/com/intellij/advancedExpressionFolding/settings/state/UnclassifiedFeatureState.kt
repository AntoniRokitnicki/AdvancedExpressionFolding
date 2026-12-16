package com.intellij.advancedExpressionFolding.settings.state

interface IUnclassifiedFeatureState {
    var semicolonsCollapse: Boolean
    var diffEditorFolding: Boolean
    // NEW OPTION VAR
}

data class UnclassifiedFeatureState(
    override var semicolonsCollapse: Boolean = false,
    override var diffEditorFolding: Boolean = false,
    // NEW OPTION VAR
) : IUnclassifiedFeatureState
