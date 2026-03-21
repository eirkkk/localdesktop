package app.polarbear

import android.content.Context
import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class MainActivity : ComponentActivity() {
    companion object {
        init {
            // Load the Rust library on start
            System.loadLibrary("localdesktop")
        }

        @JvmStatic
        external fun initLogger()

        @JvmStatic
        external fun startLinuxEnvironment(distro: String): String

        @JvmStatic
        external fun onSurfaceCreated(surface: Surface)

        @JvmStatic
        external fun onSurfaceDestroyed()

        @JvmStatic
        external fun onPointerEvent(x: Float, y: Float, action: Int)

        @JvmStatic
        external fun onKeyEvent(keycode: Int, action: Int)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize rust logger
        initLogger()

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DistroScreen(
                        onStartDistro = { distro ->
                            val result = startLinuxEnvironment(distro)
                            Toast.makeText(this, result, Toast.LENGTH_SHORT).show()
                        },
                        onToggleKeyboard = {
                            toggleKeyboard()
                        }
                    )
                }
            }
        }
    }

    private fun toggleKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
    }
}

data class Distro(val id: String, val name: String, val description: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DistroScreen(onStartDistro: (String) -> Unit, onToggleKeyboard: () -> Unit) {
    val distros = listOf(
        Distro("kali", "Kali Linux", "Advanced Penetration Testing Distribution"),
        Distro("debian", "Debian", "The Universal Operating System"),
        Distro("ubuntu", "Ubuntu", "Enterprise open source and Linux")
    )

    var selectedDistro by remember { mutableStateOf<Distro?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var isLinuxRunning by remember { mutableStateOf(false) }

    if (isLinuxRunning) {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { context ->
                    SurfaceView(context).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                MainActivity.onSurfaceCreated(holder.surface)
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int
                            ) {
                                // Handled in Rust if needed
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                MainActivity.onSurfaceDestroyed()
                            }
                        })

                        setOnTouchListener { _, event ->
                            val action = when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 1
                                MotionEvent.ACTION_MOVE -> 2
                                else -> -1
                            }

                            if (action != -1) {
                                MainActivity.onPointerEvent(event.x, event.y, action)
                            }
                            true
                        }

                        setOnKeyListener { _, keyCode, event ->
                            val action = when (event.action) {
                                KeyEvent.ACTION_DOWN -> 0
                                KeyEvent.ACTION_UP -> 1
                                else -> -1
                            }

                            if (action != -1) {
                                MainActivity.onKeyEvent(keyCode, action)
                                true
                            } else {
                                false
                            }
                        }

                        isFocusable = true
                        isFocusableInTouchMode = true
                        requestFocus()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    // Ensure LXC download map for distro ids
    val distroUrls = mapOf(
        "kali" to "https://images.linuxcontainers.org/images/kali/current/arm64/default/rootfs.tar.xz",
        "debian" to "https://images.linuxcontainers.org/images/debian/bullseye/arm64/default/rootfs.tar.xz",
        "ubuntu" to "https://images.linuxcontainers.org/images/ubuntu/jammy/arm64/default/rootfs.tar.xz"
    )

    fun downloadLxcImage(distroId: String) {
        val url = distroUrls[distroId] ?: return
        isDownloading = true

        coroutineScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val client = OkHttpClient()
                    val request = Request.Builder().url(url).build()
                    val response = client.newCall(request).execute()

                    if (!response.isSuccessful) throw IOException("Failed to download file: $response")

                    val chrootFileDir = File(context.filesDir, "chroot")
                    if (!chrootFileDir.exists()) chrootFileDir.mkdirs()

                    val outputFile = File(chrootFileDir, "$distroId-rootfs.tar.xz")

                    response.body?.byteStream()?.use { input ->
                        FileOutputStream(outputFile).use { output ->
                            input.copyTo(output)
                        }
                    }

                    // Here we would typically also extract the tar.xz,
                    // which we can trigger on the Rust side for better performance or handle it via a shell execution

                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Downloaded $distroId", Toast.LENGTH_SHORT).show()
                        isDownloading = false
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                        isDownloading = false
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                // If dragged significantly from left/right edges
                if (Math.abs(dragAmount.x) > 50) {
                    onToggleKeyboard()
                }
            }
        },
        topBar = {
            TopAppBar(
                title = { Text("Local Desktop", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            Text(
                text = "Select a Distribution",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp)
            )

            LazyColumn(modifier = Modifier.weight(1f)) {
                items(distros) { distro ->
                    DistroItem(
                        distro = distro,
                        isSelected = distro == selectedDistro,
                        onClick = { selectedDistro = distro }
                    )
                }
            }

            if (selectedDistro != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Actions for ${selectedDistro!!.name}",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { downloadLxcImage(selectedDistro!!.id) },
                                enabled = !isDownloading
                            ) {
                                Text(if (isDownloading) "Downloading..." else "Download LXC")
                            }
                            Button(
                                onClick = {
                                    onStartDistro(selectedDistro!!.id)
                                    isLinuxRunning = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text("Start Linux")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DistroItem(distro: Distro, isSelected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = distro.name,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = distro.description,
                fontSize = 14.sp,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
