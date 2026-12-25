package com.example.larkspur

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.signetsentry.SignetVerificationException
import com.signetsentry.presentVerification

class MainActivity : ComponentActivity() {
    private val model: ShopModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        setContent { LarkspurTheme { Larkspur(model, onCheckId = ::checkId) } }
    }

    /** Signet's page opens over the app and asks for the camera by itself, so the app needs no camera permission of its own. */
    private fun checkId() {
        val model = model
        model.startIdCheck { check ->
            presentVerification(this, check.url, check.callbackScheme) { result ->
                val problem = result.exceptionOrNull() as? SignetVerificationException
                // Done or closed early, the next step is the same. The ID that comes back is only a hint, so nothing here relies on it.
                model.idCheckClosed(if (problem == null || problem.code == "cancelled") null else "The ID check could not open. Update your browser and try again.")
            }
        }
    }
}
