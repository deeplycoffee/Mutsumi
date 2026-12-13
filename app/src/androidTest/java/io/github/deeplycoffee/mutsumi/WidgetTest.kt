package io.github.deeplycoffee.mutsumi

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Test

class WidgetTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun desktopLayoutStartsMasked() {
        val app = context.applicationContext as BookApplication
        val views = kotlinx.coroutines.runBlocking { app.widgetViews() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = views.apply(context,android.widget.FrameLayout(context))
            assertTrue(root.findViewById<android.widget.TextView>(R.id.balance).text.contains("••••"))
            assertTrue(root.findViewById<android.view.View>(R.id.add).isClickable)
            assertTrue(root.findViewById<android.view.View>(R.id.inbox).isClickable)
        }
    }

    @Test fun widgetRoutesAndCancellingDoNotCommit() {
        for (action in listOf(BookWidget.ADD,BookWidget.INBOX)) {
            val intent = Intent(context,MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity {
                    val model = ViewModelProvider(it)[BookModel::class.java]
                    if (action == BookWidget.ADD) assertTrue(model.editing) else assertEquals("widget",model.reviewId)
                    it.onBackPressedDispatcher.onBackPressed()
                    assertFalse(model.saving)
                }
            }
        }
    }

    @Test fun eitherPrivacyOptionOverridesTheWidgetPreference() {
        val prefs = context.getSharedPreferences("widget-test",0)
        try {
            assertTrue(prefs.widgetHidden())
            prefs.edit().putBoolean("hideWidget",false).commit()
            assertFalse(prefs.widgetHidden())
            for (key in listOf("private","app_lock")) {
                prefs.edit().putBoolean(key,true).commit()
                assertTrue(prefs.widgetHidden())
                prefs.edit().remove(key).commit()
            }
        } finally { prefs.edit().clear().commit() }
    }
}
