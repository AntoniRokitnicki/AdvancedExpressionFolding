# Diff Editor Folding (State field: diffEditorFolding)

### Diff Editor Folding
Folds both sides of a Java diff, which IntelliJ never asks the folding builders about.

_No bundled example for this setting._
It applies the folds of the other enabled options to the editors of a diff viewer.

Default: Off
Controlled by: `diffEditorFolding`
Related features: every folding option; only its folds that stay on one line are applied.

#### Behaviour

- Each side of a side-by-side diff (a commit, a review, a comparison of two revisions) gets the plugin's folds, collapsed.
- A fold that spans lines is left out, together with every fold of its group: it would shorten one side and break the line-by-line alignment of the two sides.
- A switch at the end of the diff toolbar flips the diff between the folded code (icon: a box with dots) and the code as written (icon: plain lines). The diff's own folds of unchanged lines are left alone.
- The unified diff viewer is not folded.
