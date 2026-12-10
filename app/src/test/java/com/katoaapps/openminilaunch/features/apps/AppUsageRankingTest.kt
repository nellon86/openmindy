package com.katoaapps.openminilaunch.features.apps

import android.content.ComponentName
import com.katoaapps.openminilaunch.model.LauncherAppTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUsageRankingTest {
    private fun app(label: String, pkg: String) = LauncherAppTarget(
        label = label,
        packageName = pkg,
        componentName = ComponentName(pkg, "Main"),
        userSerial = 0,
        isWorkProfile = false,
        selectionKey = "launcher:0:$pkg/Main",
    )

    private val facebook = app("Facebook", "com.facebook.lite")
    private val files = app("Files", "com.files")
    private val fit = app("Fit", "com.fit")

    private class FakeUsage(val scores: Map<String, Double>, val choices: Map<String, String> = emptyMap()) : AppSearchUsage {
        override fun score(selectionKey: String) = scores[selectionKey] ?: 0.0
        override fun choiceFor(query: String) = choices[query]
    }

    @Test fun mostUsedComesFirstAmongEqualMatches() {
        val matcher = AppSearchMatcher({ "" }, usage = FakeUsage(mapOf(files.selectionKey to 5.0, facebook.selectionKey to 1.0)))
        assertEquals(listOf("Files", "Facebook", "Fit"), matcher.rank(listOf(facebook, files, fit), "f").map { it.target.label })
    }

    @Test fun lastChoiceForTheQueryWins() {
        val matcher = AppSearchMatcher(
            { "" },
            usage = FakeUsage(mapOf(files.selectionKey to 5.0), choices = mapOf("f" to facebook.selectionKey)),
        )
        assertEquals("Facebook", matcher.rank(listOf(facebook, files, fit), "f").first().target.label)
    }

    @Test fun exactNameStillBeatsUsage() {
        val matcher = AppSearchMatcher({ "" }, usage = FakeUsage(mapOf(files.selectionKey to 50.0)))
        assertEquals("Fit", matcher.rank(listOf(facebook, files, fit), "fit").first().target.label)
    }

    @Test fun withoutUsageTheOrderIsUnchanged() {
        val targets = listOf(fit, files, facebook)
        val plain = AppSearchMatcher({ "" }).rank(targets, "f").map { it.target.label }
        val unused = AppSearchMatcher({ "" }, usage = FakeUsage(emptyMap())).rank(targets, "f").map { it.target.label }
        assertEquals(plain, unused)
    }

    @Test fun scoresHalveEveryTwoWeeks() {
        assertEquals(1.0, AppUsageRanking.decay(2.0, 14L * 24 * 60 * 60 * 1000), 1e-9)
    }
}
