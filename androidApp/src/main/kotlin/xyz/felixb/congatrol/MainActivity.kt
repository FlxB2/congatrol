package xyz.felixb.congatrol

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import xyz.felixb.congatrol.di.requestDemoRobot
import xyz.felixb.congatrol.widget.RobotWidget

class MainActivity : ComponentActivity() {
    private val localNetworkRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                // The widgets could not reach the robot until now.
                RobotWidget.refresh(this)
            } else {
                Toast.makeText(this, R.string.local_network_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val demo = isDebuggable() && demoRequested()
        // Before setContent, so the invented robot is in place before any screen asks for one.
        if (savedInstanceState == null && demo) requestDemoRobot()
        // The invented robot is not on the network, and a dialog would only be in the way of the
        // end-to-end flows. The app polls the robot, so it connects by itself once this is granted.
        if (savedInstanceState == null && !demo) requestLocalNetworkAccess()
        setContent {
            // UIAutomator matches by resource-id, and Compose emits none of its own. Setting this
            // once at the root turns every `Modifier.testTag(...)` below into one.
            App(modifier = Modifier.semantics { testTagsAsResourceId = true })
        }
    }

    override fun onStop() {
        super.onStop()
        // The robot may have been started, named or moved to another address in here.
        RobotWidget.refresh(this)
    }

    /**
     * From Android 17 an app that targets it may only talk to the home network, where the robot
     * is, with `ACCESS_LOCAL_NETWORK`: without it the connection just times out. It is a runtime
     * permission, so ask — before that Android grants it with `INTERNET`, and there is nothing to ask.
     */
    private fun requestLocalNetworkAccess() {
        if (Build.VERSION.SDK_INT < LOCAL_NETWORK_SDK) return
        val permission = android.Manifest.permission.ACCESS_LOCAL_NETWORK
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return
        localNetworkRequest.launch(permission)
    }

    /** `demo` as a launch extra: `adb shell am start ... --ez demo true`. */
    private fun demoRequested(): Boolean {
        val extras = intent?.extras ?: return false
        return extras.getBoolean("demo", false) || extras.getString("demo") == "true"
    }

    private fun isDebuggable(): Boolean = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private companion object {
        /** Android 17, the first release with `ACCESS_LOCAL_NETWORK`. */
        const val LOCAL_NETWORK_SDK = 37
    }
}
