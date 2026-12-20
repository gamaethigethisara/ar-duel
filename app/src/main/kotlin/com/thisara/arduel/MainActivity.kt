package com.thisara.arduel

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.*
import android.net.wifi.WifiManager
import android.os.*
import android.provider.Settings
import android.util.Size
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.*
import java.net.*
import java.util.concurrent.Executors
import kotlin.concurrent.thread

enum class Screen { HOME, HOST, JOIN, GAME }

class MainActivity : ComponentActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var feel: Feel
    private var screen by mutableStateOf(Screen.HOME)
    private var name by mutableStateOf("")
    private var notice by mutableStateOf<String?>(null)
    private var found by mutableStateOf(listOf<Found>())
    private var dialing by mutableStateOf(false)
    private var over by mutableStateOf(false)
    private var waitingRematch by mutableStateOf(false)
    private var foeName by mutableStateOf("")
    private var needCamera by mutableStateOf(false)
    private var afterCamera: (() -> Unit)? = null

    private var host: Host? = null
    private var finder: Finder? = null
    private var link: Link? = null
    private var match: Match? = null
    private var dummy: Dummy? = null
    private var view: GameView? = null
    private var preview: PreviewView? = null
    private var stage: FrameLayout? = null
    private var judge = ShotJudge { match?.landed(it) }
    private val eyeThread = Executors.newSingleThreadExecutor()
    private var tracker: Tracker? = null
    private var cameras: ProcessCameraProvider? = null
    private var turn = 0      // raised whenever a link or search is dropped, so late callbacks are ignored

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val go = afterCamera; afterCamera = null
        if (ok) go?.invoke() else needCamera = true
    }
    private val clock = { SystemClock.elapsedRealtime() }
    private val ticker = object : Runnable { override fun run() { match?.tick(); dummy?.tick(); if (match != null) ui.postDelayed(this, 30) } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        feel = Feel(this)
        val prefs = getSharedPreferences("me", Context.MODE_PRIVATE)
        name = prefs.getString("name", null) ?: cleanName(Build.MODEL)
        setContent { App(onName = { name = it.take(14); prefs.edit().putString("name", name).apply() }) }
    }

    override fun onWindowFocusChanged(has: Boolean) {
        super.onWindowFocusChanged(has)
        if (has) fullScreen()
    }

    private fun fullScreen() {
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStop() { super.onStop(); if (screen == Screen.GAME) leave(null) }
    override fun onDestroy() { leave(null); feel.close(); eyeThread.shutdown(); super.onDestroy() }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (screen == Screen.GAME && !over && (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (e.repeatCount == 0) fire()
            return true
        }
        return super.onKeyDown(code, e)
    }

    private fun withCamera(go: () -> Unit) {
        notice = null
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) go()
        else { afterCamera = go; askCamera.launch(Manifest.permission.CAMERA) }
    }

    // ---- connecting ----

    private fun hostGame() = withCamera {
        drop()
        val mine = turn
        try {
            host = Host(cleanName(name)) { s -> ui.post { if (mine == turn) connect(s) else s.close() } }.also { it.open() }
            screen = Screen.HOST
        } catch (_: Exception) { notice = "Could not open a game. Close AR Duel fully and try again." }
    }

    private fun joinGame() = withCamera {
        drop(); found = emptyList(); dialing = false; screen = Screen.JOIN
        val mine = turn
        finder = Finder(::routes) { f -> ui.post {
            if (mine == turn && found.none { it.address == f.address }) found = found.filter { it.name != f.name } + f
        } }.also { it.open() }
    }

    private fun dialTo(address: () -> InetAddress, first: Route?) {
        if (dialing) return
        dialing = true; notice = null
        val mine = turn; val ways = (listOfNotNull(first) + routes()).distinct()
        thread {
            val s = try { dial(address(), ways) } catch (_: Exception) { null }
            ui.post {
                if (mine != turn) { s?.close(); return@post }
                dialing = false
                if (s != null) connect(s) else notice = "Could not reach that phone. Check both are on the same Wi-Fi or hotspot."
            }
        }
    }

    private fun connect(s: Socket) {
        drop()
        val mine = turn
        link = Link(s, cleanName(name),
            onReady = { foe -> ui.post { if (mine == turn) startGame(foe) } },
            onLine = { l -> ui.post { if (mine == turn) match?.receive(l) } },
            onLost = { ui.post { if (mine == turn) leave(if (foeName.isEmpty()) "Connection lost." else "$foeName left or the connection was lost.") } }
        ).also { it.open() }
    }

    /** Wi-Fi (even without internet) first, then whatever else the phone has. */
    private fun routes(): List<Route> {
        val cm = getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val wifi = cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }.map { WifiRoute(it, cm) }
        return wifi + Route.Default
    }

    private data class WifiRoute(val net: Network, val cm: ConnectivityManager) : Route {
        override fun prepare(s: DatagramSocket) = net.bindSocket(s)
        override fun socket(): Socket = net.socketFactory.createSocket()
        override fun targets(): List<InetAddress> {
            val p = cm.getLinkProperties(net) ?: return emptyList()
            val gateways = p.routes.mapNotNull { it.gateway }.filter { it is Inet4Address && !it.isAnyLocalAddress }
            val own = NetworkInterface.getByName(p.interfaceName ?: "")?.interfaceAddresses?.mapNotNull { it.broadcast }.orEmpty()
            return (own + gateways + InetAddress.getByName("255.255.255.255")).distinct()
        }
    }

    private fun myAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && Regex("^(wlan|ap|swlan|softap|wifi|eth|rndis).*").matches(it.name) }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
    } catch (_: Exception) { emptyList() }

    // ---- playing ----

    private fun startGame(foe: String?) {
        foeName = foe ?: "Target"; over = false; waitingRematch = false; notice = null; judge.clear()
        val show = { fx: Fx -> onFx(fx) }
        match = if (foe == null) {
            val d = Dummy(clock) { r -> ui.post { match?.receive(r) } }; dummy = d
            Match(clock, { d.receive(it) }, show)
        } else Match(clock, { link?.send(it) }, show)
        screen = Screen.GAME; fullScreen()
        ui.removeCallbacks(ticker); ui.post(ticker)
    }

    private fun onFx(fx: Fx) {
        feel.play(fx); view?.show(fx)
        if (fx == Fx.WIN || fx == Fx.LOSE) { over = true; waitingRematch = false }
        if (fx == Fx.BEEP) { over = false }
    }

    private fun fire() { if (match?.fire() == true) judge.shot(clock()) }

    private fun buildStage(): FrameLayout {
        stage?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); return it }
        val pv = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER }
        val gv = GameView(this).also { it.onFire = ::fire; it.onReload = { match?.reload() } }
        preview = pv; view = gv
        val f = FrameLayout(this).apply { addView(pv); addView(gv) }
        ViewCompat.setOnApplyWindowInsetsListener(f) { _, i ->
            val c = i.getInsets(WindowInsetsCompat.Type.displayCutout()); gv.safeLeft = c.left; gv.safeRight = c.right; i
        }
        stage = f; startCamera(pv)
        return f
    }

    private fun startCamera(pv: PreviewView) {
        val eye = Tracker { b -> ui.post { if (match != null) { if (b != null) view?.body = b; judge.seen(b, clock()) } } }
        tracker = eye
        val ask = ProcessCameraProvider.getInstance(this)
        ask.addListener({
            if (tracker !== eye) return@addListener
            try {
                val p = ask.get(); cameras = p
                val wide = AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                val turnNow = pv.display?.rotation ?: @Suppress("DEPRECATION") windowManager.defaultDisplay.rotation
                val show = Preview.Builder().setTargetRotation(turnNow).setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(wide).build()).build()
                show.surfaceProvider = pv.surfaceProvider
                val look = ImageAnalysis.Builder().setTargetRotation(turnNow).setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(wide)
                        .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build()).build()
                look.setAnalyzer(eyeThread, eye)
                p.unbindAll()
                val back = if (p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                p.bindToLifecycle(this, back, show, look)
                turner = object : android.view.OrientationEventListener(this) {
                    override fun onOrientationChanged(o: Int) {
                        val r = pv.display?.rotation ?: return
                        if (r != look.targetRotation) { look.targetRotation = r; show.targetRotation = r }
                    }
                }.also { it.enable() }
            } catch (_: Exception) { leave("The camera could not be opened. Close other camera apps and try again.") }
        }, ContextCompat.getMainExecutor(this))
    }
    private var turner: android.view.OrientationEventListener? = null

    private fun drop() {
        turn++
        host?.close(); host = null; finder?.close(); finder = null; link?.close(); link = null
    }

    private fun leave(why: String?) {
        drop(); match = null; dummy = null; judge.clear(); ui.removeCallbacks(ticker)
        turner?.disable(); turner = null
        cameras?.unbindAll(); cameras = null
        tracker?.let { t -> eyeThread.execute { t.close() } }; tracker = null
        stage = null; view = null; preview = null
        over = false; dialing = false; notice = why; foeName = ""; screen = Screen.HOME
    }

    // ---- screens ----

    private val ink = Color(0xFF0E1114); private val panel = Color(0xFF1A1F24); private val paper = Color(0xFFF2F0EA)
    private val dim = Color(0xFFA3A9AD); private val hot = Color(0xFFF0592A)
    private val face = FontFamily(Typeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)))

    @Composable private fun App(onName: (String) -> Unit) {
        MaterialTheme(colorScheme = darkColorScheme(primary = hot, onPrimary = Color.White, background = ink, surface = panel, onSurface = paper, outline = Color(0xFF4A5258))) {
            Surface(Modifier.fillMaxSize(), color = ink, contentColor = paper) {
                BackHandler(screen != Screen.HOME) { leave(null) }
                when (screen) {
                    Screen.HOME -> Home(onName)
                    Screen.HOST -> HostScreen()
                    Screen.JOIN -> JoinScreen()
                    Screen.GAME -> Game()
                }
                if (needCamera) AlertDialog({ needCamera = false }, title = { Text("Camera needed") },
                    text = { Text("AR Duel shows the real world through your camera. Allow the camera in the app's settings.") },
                    confirmButton = { TextButton({ needCamera = false; startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) { Text("Open settings") } },
                    dismissButton = { TextButton({ needCamera = false }) { Text("Not now") } })
            }
        }
    }

    @Composable private fun Big(text: String, main: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp); val m = Modifier.fillMaxWidth().height(52.dp)
        val label = @Composable { Text(text, fontFamily = face, fontSize = 19.sp) }
        if (main) Button(onClick, m, enabled, shape) { label() }
        else OutlinedButton(onClick, m, enabled, shape, colors = ButtonDefaults.outlinedButtonColors(contentColor = paper)) { label() }
    }

    @Composable private fun Notice() { notice?.let { Text(it, color = hot, fontSize = 15.sp, lineHeight = 20.sp) } }

    @Composable private fun Home(onName: (String) -> Unit) {
        val start = remember { FocusRequester() }; val focus = LocalFocusManager.current
        LaunchedEffect(Unit) { start.requestFocus() }      // keeps the keyboard closed until the name is tapped
        Row(Modifier.fillMaxSize().focusRequester(start).focusable().safeDrawingPadding()) {
            Box(Modifier.weight(1.1f).fillMaxHeight()) {
                Image(painterResource(R.drawable.gun_09), null, Modifier.fillMaxHeight().align(Alignment.CenterEnd).padding(top = 124.dp, bottom = 12.dp), contentScale = ContentScale.Fit)
                Column(Modifier.padding(start = 32.dp, top = 28.dp)) {
                    Text("AR Duel", fontFamily = face, fontSize = 60.sp, lineHeight = 62.sp)
                    Text("Two phones. One real place.", color = dim, fontSize = 17.sp)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 20.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                OutlinedTextField(name, onName, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() }, shape = RoundedCornerShape(10.dp))
                Big("Create game") { hostGame() }
                Big("Join game") { joinGame() }
                Big("Practice alone", main = false) { withCamera { drop(); startGame(null) } }
                Notice()
            }
        }
    }

    @Composable private fun Frame(title: String, left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
        Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 32.dp, vertical = 22.dp), Arrangement.spacedBy(36.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
                Text(title, fontFamily = face, fontSize = 36.sp, lineHeight = 40.sp); left()
                Spacer(Modifier.weight(1f)); TextButton({ leave(null) }, contentPadding = PaddingValues(0.dp)) { Text("Back", color = dim, fontSize = 17.sp) }
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) { right() }
        }
    }

    @Composable private fun Step(n: Int, s: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        Text("$n", color = hot, fontFamily = face, fontSize = 20.sp); Text(s, fontSize = 17.sp, lineHeight = 23.sp)
    }

    @Composable private fun HostScreen() {
        val ips by produceState(listOf<String>()) { while (true) { value = myAddresses(); kotlinx.coroutines.delay(1500) } }
        Frame("Waiting for the other phone", left = {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            if (ips.isEmpty()) Text("Turn on this phone's hotspot, or join a Wi-Fi network.", color = hot, fontSize = 16.sp)
            else Text("This phone's address: " + ips.joinToString(" or "), color = dim, fontSize = 16.sp)
        }, right = {
            Step(1, "Put both phones on the same Wi-Fi. No Wi-Fi? Turn on this phone's hotspot and connect the other phone to it.")
            Step(2, "On the other phone, open AR Duel and tap Join game.")
            Step(3, "Watch where you walk. Play away from roads and stairs.")
        })
    }

    @Composable private fun JoinScreen() {
        var ip by remember { mutableStateOf("") }
        val keys = LocalSoftwareKeyboardController.current
        Frame("Games nearby", left = {
            if (found.isEmpty()) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Looking for a phone that tapped Create game…", color = dim, fontSize = 16.sp) }
            for (f in found) Big(if (dialing) "Connecting…" else "Play ${f.name}", enabled = !dialing) { dialTo({ f.address }, f.route) }
            Notice()
        }, right = {
            Text("Not showing up? Type the address shown on the other phone.", fontSize = 16.sp, lineHeight = 22.sp)
            OutlinedTextField(ip, { v -> ip = v.filter { it.isDigit() || it == '.' }.take(15) }, Modifier.fillMaxWidth(), label = { Text("Address") }, placeholder = { Text("192.168.43.1") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(10.dp))
            val ok = ip.split('.').let { p -> p.size == 4 && p.all { (it.toIntOrNull() ?: 999) <= 255 } }
            Big("Connect", main = false, enabled = ok && !dialing) { keys?.hide(); dialTo({ InetAddress.getByName(ip) }, null) }
        })
    }

    @Composable private fun Game() {
        Box(Modifier.fillMaxSize()) {
            AndroidView({ buildStage() }, Modifier.fillMaxSize(), update = { view?.let { v -> v.match = match; v.myName = cleanName(name); v.foeName = foeName; v.invalidate() } })
            if (over) match?.let { m ->
                Column(Modifier.fillMaxSize().background(ink.copy(alpha = .82f)).safeDrawingPadding(), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    Text(if (m.kills == m.deaths) "Draw" else if (m.kills > m.deaths) "You win" else "$foeName wins", fontFamily = face, fontSize = 56.sp, lineHeight = 60.sp)
                    Text("${m.kills} – ${m.deaths}", fontSize = 24.sp, color = dim)
                    Row(Modifier.width(420.dp), Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.weight(1f)) { Big("Leave", main = false) { leave(null) } }
                        Box(Modifier.weight(1f)) { Big(if (waitingRematch) "Waiting…" else "Rematch", enabled = !waitingRematch) { waitingRematch = true; m.rematch() } }
                    }
                }
            }
        }
    }
}
