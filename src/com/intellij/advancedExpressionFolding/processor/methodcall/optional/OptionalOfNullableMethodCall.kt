package com.intellij.advancedExpressionFolding.processor.methodcall.optional

import com.intellij.advancedExpressionFolding.expression.Expression
import com.intellij.advancedExpressionFolding.expression.operation.optional.OptionalMapSafeCallParam
import com.intellij.advancedExpressionFolding.expression.operation.optional.OptionalOfNullable
import com.intellij.advancedExpressionFolding.processor.methodcall.Context
import com.intellij.advancedExpressionFolding.processor.reference.MethodReferenceExt
import com.intellij.advancedExpressionFolding.processor.util.Helper
import com.intellij.psi.PsiExpression
import com.intellij.psi.PsiMethodCallExpression
import com.intellij.psi.PsiMethodReferenceExpression
import com.intellij.psi.PsiReferenceExpression

class OptionalOfNullableMethodCall : AbstractOptionalMethodCall() {
    override val methodNames by lazy { listOf("ofNullable") }

    override fun onSingleArgument(
        element: PsiMethodCallExpression,
        context: Context,
        argument: PsiExpression,
        argumentExpression: Expression
    ): Expression? {
        if (Helper.hasOptionalChainOperations(element) && !isFollowedByMapWithoutSafeCall(element)) {
            return OptionalOfNullable(
                element,
                element.textRange,
                context.getOperands()
            )
        }
        return null
    }

    // Without `?.` the hidden wrapper would leave `value.map(...)`, read as if the nullable value were an Optional
    private fun isFollowedByMapWithoutSafeCall(element: PsiMethodCallExpression): Boolean {
        val nextCall = (element.parent as? PsiReferenceExpression)?.parent as? PsiMethodCallExpression ?: return false
        if (nextCall.methodExpression.referenceName !in listOf("map", "flatMap")) {
            return false
        }
        val mapper = nextCall.argumentList.expressions.singleOrNull() as? PsiMethodReferenceExpression ?: return true
        return MethodReferenceExt.createExpression(mapper) !is OptionalMapSafeCallParam
    }
}
