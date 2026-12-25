package com.crowleysimon.contacts.testing.robots

import com.crowleysimon.contacts.testing.permissionsRule
import dagger.hilt.android.testing.HiltAndroidRule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Owns Hilt, pre-launch permissions, and MainActivity in the established rule order. */
class ContactsFlowHarness(
    testInstance: Any,
    vararg permissions: String,
) : TestRule {
    val app = ContactsAppRobot()

    private val hiltRule = HiltAndroidRule(testInstance)
    private val permissionsRule = permissionsRule(*permissions)
    private val ruleChain = org.junit.rules.RuleChain
        .outerRule(hiltRule)
        .around(permissionsRule)
        .around(app)

    override fun apply(base: Statement, description: Description): Statement = ruleChain.apply(base, description)

    fun inject() = hiltRule.inject()
}
