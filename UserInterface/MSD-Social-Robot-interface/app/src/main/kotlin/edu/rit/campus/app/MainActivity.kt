package edu.rit.campus.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import edu.rit.campus.app.ui.OfflineCampusApp

class MainActivity : ComponentActivity() {
    private lateinit var model: OfflineCampusViewModel
    private val importFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) model.importPackage(uri)
    }
    private val pairFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) model.pairRobot(uri)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[OfflineCampusViewModel::class.java]
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window,window.decorView).apply {
            systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent { OfflineCampusApp(model,::openOfficialUrl,
            { importFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) },
            { pairFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) }) }
    }
    override fun onUserInteraction() { super.onUserInteraction();if(::model.isInitialized)model.touch() }
    override fun onStart() { super.onStart();if(::model.isInitialized)model.foreground(true) }
    override fun onStop() { if(::model.isInitialized)model.foreground(false);super.onStop() }
    private fun openOfficialUrl(url:String) {
        val uri=android.net.Uri.parse(url)
        if(uri.scheme!="https" || uri.userInfo!=null || uri.port !in listOf(-1,443) || !(uri.host=="rit.edu" || uri.host?.endsWith(".rit.edu")==true)) {
            Toast.makeText(this,"This link is not an approved campus resource.",Toast.LENGTH_LONG).show();return
        }
        try { startActivity(Intent(Intent.ACTION_VIEW,uri)) }
        catch(_:ActivityNotFoundException) { Toast.makeText(this,"No browser is installed on this tablet.",Toast.LENGTH_LONG).show() }
    }
}
