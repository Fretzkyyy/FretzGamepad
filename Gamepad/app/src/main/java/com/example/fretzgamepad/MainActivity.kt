package com.example.fretzgamepad

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import androidx.core.content.edit
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val PinkGradientStart = Color(0xFFF25A82)
private val PurpleGradientEnd = Color(0xFF7438E2)
private val MenuButtonBlue = Color(0xFF0D47A1)
private val MenuTextDark = Color(0xFF1E1E24)
private val ExitRed = Color(0xFFE52C2C)
private val TranslucentDark = Color(0xDD10141D)

private enum class AppScreen {
    MENU, CONTROLLER, SETTINGS, FAQ, CUSTOMIZER
}

private enum class SettingsCategory {
    GENERAL, CONTROL, SOUND
}

data class SingleButtonConfig(
    val offset: Offset = Offset.Zero,
    val scale: Float = 1.0f
)

data class GamepadLayoutState(
    val opacity: Float = 1.0f,
    val joystickMode: String = "STATIC",
    val buttonConfigs: Map<String, SingleButtonConfig> = emptyMap()
) {
    fun getConfig(id: String): SingleButtonConfig = buttonConfigs[id] ?: SingleButtonConfig()
}

object GamepadStorage {
    private const val PREFS_NAME = "fretz_gamepad_layout"

    fun saveLayout(context: Context, state: GamepadLayoutState) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putFloat("opacity", state.opacity)
            putString("joystick_mode", state.joystickMode)

            val knownIds = listOf("LT", "LB", "RT", "RB", "VIEW", "HOME", "MENU", "L3", "R3", "CLOSE", "DPAD", "LEFT_JOYSTICK", "RIGHT_JOYSTICK", "Y", "X", "B", "A")
            for (id in knownIds) {
                val cfg = state.buttonConfigs[id]
                if (cfg != null) {
                    putFloat("x_$id", cfg.offset.x)
                    putFloat("y_$id", cfg.offset.y)
                    putFloat("scale_$id", cfg.scale)
                } else {
                    remove("x_$id")
                    remove("y_$id")
                    remove("scale_$id")
                }
            }
        }
    }

    fun loadLayout(context: Context): GamepadLayoutState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val opacity = prefs.getFloat("opacity", 1.0f)
        val joystickMode = prefs.getString("joystick_mode", "STATIC") ?: "STATIC"
        val map = mutableMapOf<String, SingleButtonConfig>()

        val knownIds = listOf("LT", "LB", "RT", "RB", "VIEW", "HOME", "MENU", "L3", "R3", "CLOSE", "DPAD", "LEFT_JOYSTICK", "RIGHT_JOYSTICK", "Y", "X", "B", "A")
        for (id in knownIds) {
            if (prefs.contains("scale_$id")) {
                val x = prefs.getFloat("x_$id", 0f)
                val y = prefs.getFloat("y_$id", 0f)
                val scale = prefs.getFloat("scale_$id", 1.0f)
                map[id] = SingleButtonConfig(Offset(x, y), scale)
            }
        }
        return GamepadLayoutState(opacity = opacity, joystickMode = joystickMode, buttonConfigs = map)
    }

    fun saveSavedIp(context: Context, ip: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString("saved_wifi_ip", ip) }
    }

    fun loadSavedIp(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString("saved_wifi_ip", "192.168.1.50") ?: "192.168.1.50"
    }
}

fun idDisplayName(id: String): String {
    return when (id) {
        "LEFT_JOYSTICK" -> "Left Joystick"
        "RIGHT_JOYSTICK" -> "Right Joystick"
        "DPAD" -> "D-Pad Cross"
        "VIEW" -> "Select (\u29C9)"
        "HOME" -> "Home (2)"
        "MENU" -> "Menu (\u2261)"
        "L3" -> "L-Stick Click"
        "R3" -> "R-Stick Click"
        "CLOSE" -> "Close Button (\u2715)"
        else -> "$id Button"
    }
}

// Built-in digital button sound
object FretzSound {
    var enabled = true
    private var volume = 35
    private var generator: ToneGenerator? = null

    fun initialize() {
        release()
        generator = ToneGenerator(AudioManager.STREAM_MUSIC, volume)
    }

    fun play() {
        if (enabled) {
            generator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 35)
        }
    }

    fun setVolume(value: Int) {
        volume = value.coerceIn(0, 100)
        initialize()
    }

    fun release() {
        generator?.release()
        generator = null
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        FretzSound.initialize()
        GamepadTransport.init()
        UsbGamepadServer.start()

        setContent {
            MaterialTheme {
                FretzApp(onExit = { finish() })
            }
        }
    }

    override fun onDestroy() {
        UsbGamepadServer.stop()
        FretzSound.release()
        super.onDestroy()
    }
}

@Composable
fun FretzApp(onExit: () -> Unit) {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(AppScreen.MENU) }
    var soundEnabled by remember { mutableStateOf(true) }
    var soundVolume by remember { mutableFloatStateOf(35f) }
    var layoutState by remember { mutableStateOf(GamepadStorage.loadLayout(context)) }

    BackHandler(enabled = screen != AppScreen.MENU) {
        screen = if (screen == AppScreen.CUSTOMIZER) {
            AppScreen.SETTINGS
        } else {
            AppScreen.MENU
        }
    }

    when (screen) {
        AppScreen.MENU -> MainMenu(
            onStart = { screen = AppScreen.CONTROLLER },
            onSettings = { screen = AppScreen.SETTINGS },
            onFaq = { screen = AppScreen.FAQ },
            onExit = onExit
        )

        AppScreen.CONTROLLER -> ControllerScreen(
            layoutState = layoutState,
            onMenu = { screen = AppScreen.MENU }
        )

        AppScreen.SETTINGS -> SettingsScreen(
            onBack = { screen = AppScreen.MENU },
            soundEnabled = soundEnabled,
            onSoundChange = {
                soundEnabled = it
                FretzSound.enabled = it
            },
            soundVolume = soundVolume,
            onVolumeChange = {
                soundVolume = it
                FretzSound.setVolume(it.toInt())
            },
            onCustomizeLayout = {
                screen = AppScreen.CUSTOMIZER
            }
        )

        AppScreen.CUSTOMIZER -> LayoutCustomizerScreen(
            currentLayout = layoutState,
            onSaveLayout = { newLayout ->
                layoutState = newLayout
            },
            onExit = {
                screen = AppScreen.SETTINGS
            }
        )

        AppScreen.FAQ -> InfoScreen("FAQ", {
            screen = AppScreen.MENU
        }) {
            FaqItem("How do I start?", "Press START in the main menu.")
            FaqItem(
                "Does it connect to my PC?",
                "PC connection is still being developed."
            )
            FaqItem(
                "How do I return?",
                "Press your phone's Back button."
            )
        }
    }
}

@Composable
fun MainMenu(
    onStart: () -> Unit,
    onSettings: () -> Unit,
    onFaq: () -> Unit,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(PinkGradientStart, PurpleGradientEnd)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 16.dp, horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.weight(1f))

            // Main Title
            Text(
                text = "Fretz",
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                color = MenuTextDark,
                lineHeight = 44.sp
            )
            Text(
                text = "Gamepad",
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                color = MenuTextDark,
                lineHeight = 48.sp,
                modifier = Modifier.padding(bottom = 24.dp)
            )

            // 2x2 Grid of Menu Buttons
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 480.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MainMenuGridButton(
                        text = "Start",
                        textColor = MenuTextDark,
                        onClick = onStart,
                        modifier = Modifier.weight(1f)
                    )
                    MainMenuGridButton(
                        text = "Settings",
                        textColor = MenuTextDark,
                        onClick = onSettings,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MainMenuGridButton(
                        text = "FAQ",
                        textColor = MenuTextDark,
                        onClick = onFaq,
                        modifier = Modifier.weight(1f)
                    )
                    MainMenuGridButton(
                        text = "Exit",
                        textColor = ExitRed,
                        onClick = onExit,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Footer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text(
                    text = "Version 0.1",
                    fontSize = 13.sp,
                    color = MenuTextDark,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Made by Fretzky",
                    fontSize = 13.sp,
                    color = MenuTextDark,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun MainMenuGridButton(
    text: String,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(64.dp)
            .shadow(4.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(MenuButtonBlue)
            .clickable {
                FretzSound.play()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}

@Preview(name = "Main Menu Landscape", device = "spec:width=891dp,height=411dp,dpi=240", showSystemUi = true)
@Composable
fun MainMenuLandscapePreview() {
    MaterialTheme {
        MainMenu(onStart = {}, onSettings = {}, onFaq = {}, onExit = {})
    }
}

@Preview(name = "Main Menu Portrait", device = Devices.PHONE, showSystemUi = true)
@Composable
fun MainMenuPortraitPreview() {
    MaterialTheme {
        MainMenu(onStart = {}, onSettings = {}, onFaq = {}, onExit = {})
    }
}

@Preview(name = "Controller Screen Landscape", device = "spec:width=891dp,height=411dp,dpi=240", showSystemUi = true)
@Composable
fun ControllerScreenPreview() {
    MaterialTheme {
        ControllerScreen(onMenu = {})
    }
}

@Preview(name = "Settings Screen Landscape", device = "spec:width=891dp,height=411dp,dpi=240", showSystemUi = true)
@Composable
fun SettingsScreenPreview() {
    MaterialTheme {
        SettingsScreen(
            onBack = {},
            soundEnabled = true,
            onSoundChange = {},
            soundVolume = 35f,
            onVolumeChange = {},
            onCustomizeLayout = {}
        )
    }
}

@Preview(name = "Layout Customizer Landscape", device = "spec:width=891dp,height=411dp,dpi=240", showSystemUi = true)
@Composable
fun LayoutCustomizerScreenPreview() {
    MaterialTheme {
        LayoutCustomizerScreen(
            currentLayout = GamepadLayoutState(),
            onSaveLayout = {},
            onExit = {}
        )
    }
}

@Composable
fun MenuButton(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = MenuButtonBlue,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(color)
            .clickable {
                FretzSound.play()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

// SETTINGS SCREEN

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    soundEnabled: Boolean,
    onSoundChange: (Boolean) -> Unit,
    soundVolume: Float,
    onVolumeChange: (Float) -> Unit,
    onCustomizeLayout: () -> Unit
) {
    var selectedCategory by remember {
        mutableStateOf(SettingsCategory.GENERAL)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(PinkGradientStart, PurpleGradientEnd)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
        ) {
            Text(
                "SETTINGS",
                color = MenuTextDark,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif
            )

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Category navigation
                Column(
                    modifier = Modifier
                        .width(160.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsTab(
                        "GENERAL",
                        selectedCategory == SettingsCategory.GENERAL
                    ) {
                        selectedCategory = SettingsCategory.GENERAL
                    }

                    SettingsTab(
                        "CONTROL",
                        selectedCategory == SettingsCategory.CONTROL
                    ) {
                        selectedCategory = SettingsCategory.CONTROL
                    }

                    SettingsTab(
                        "SOUND",
                        selectedCategory == SettingsCategory.SOUND
                    ) {
                        selectedCategory = SettingsCategory.SOUND
                    }
                }

                // Selected category content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .shadow(6.dp, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .background(TranslucentDark)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp)
                ) {
                    when (selectedCategory) {
                        SettingsCategory.GENERAL -> {
                            Text(
                                "GENERAL",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(20.dp))

                            SettingLabel("Application")
                            SettingDescription("Fretz Gamepad")

                            Spacer(Modifier.height(16.dp))

                            SettingLabel("Version")
                            SettingDescription("0.1")

                            Spacer(Modifier.height(16.dp))

                            SettingLabel("Appearance")
                            SettingDescription("Gradient theme")
                        }

                        SettingsCategory.CONTROL -> {
                            val context = LocalContext.current
                            var wifiIpInput by remember { mutableStateOf(GamepadStorage.loadSavedIp(context)) }
                            var isConnecting by remember { mutableStateOf(false) }
                            var wifiStatusMsg by remember { mutableStateOf<String?>(null) }
                            var isWifiConnected by remember { mutableStateOf(WifiGamepadClient.isConnected) }

                            DisposableEffect(Unit) {
                                WifiGamepadClient.setConnectionListener { connected ->
                                    isWifiConnected = connected
                                }
                                onDispose {
                                    WifiGamepadClient.setConnectionListener(null)
                                }
                            }

                            Text(
                                "CONTROL & WI-FI PAIRING",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(14.dp))

                            SettingLabel("Wi-Fi Direct Connection")
                            SettingDescription("Enter Windows PC LAN IP address (Port 5000)")

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                androidx.compose.material3.OutlinedTextField(
                                    value = wifiIpInput,
                                    onValueChange = {
                                        wifiIpInput = it
                                        GamepadStorage.saveSavedIp(context, it)
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).height(50.dp),
                                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.White,
                                        unfocusedTextColor = Color.White,
                                        focusedBorderColor = Color(0xFF42A66A),
                                        unfocusedBorderColor = Color(0xFF9AA7B8)
                                    )
                                )

                                Box(
                                    modifier = Modifier
                                        .height(46.dp)
                                        .shadow(4.dp, RoundedCornerShape(12.dp))
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isWifiConnected) Color(0xFFE05252) else Color(0xFF42A66A))
                                        .clickable {
                                            FretzSound.play()
                                            if (isWifiConnected) {
                                                WifiGamepadClient.disconnect()
                                                wifiStatusMsg = "Disconnected"
                                            } else {
                                                isConnecting = true
                                                wifiStatusMsg = "Connecting..."
                                                WifiGamepadClient.connect(wifiIpInput.trim()) { success, err ->
                                                    isConnecting = false
                                                    wifiStatusMsg = if (success) "Connected to ${wifiIpInput.trim()}!" else (err ?: "Connection failed")
                                                }
                                            }
                                        }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (isWifiConnected) "Disconnect" else if (isConnecting) "Connecting..." else "Connect",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            if (wifiStatusMsg != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    wifiStatusMsg!!,
                                    color = if (isWifiConnected) Color(0xFF42A66A) else Color(0xFFFFB74D),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(Modifier.height(14.dp))

                            SettingLabel("Controller layout")
                            SettingDescription("Customize button positions, size, and opacity.")

                            Spacer(Modifier.height(8.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .shadow(4.dp, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MenuButtonBlue)
                                    .clickable {
                                        FretzSound.play()
                                        onCustomizeLayout()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Customize button layout",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        SettingsCategory.SOUND -> {
                            Text(
                                "SOUND",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(20.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    SettingLabel("Button click sound")
                                    SettingDescription("Soft digital UI sound")
                                }

                                Switch(
                                    checked = soundEnabled,
                                    onCheckedChange = onSoundChange
                                )
                            }

                            Spacer(Modifier.height(22.dp))

                            SettingLabel("Sound volume")

                            Slider(
                                value = soundVolume,
                                onValueChange = onVolumeChange,
                                valueRange = 0f..100f,
                                enabled = soundEnabled
                            )

                            Text(
                                "${soundVolume.toInt()}%",
                                color = Color(0xFFCCCCCC),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            MenuButton(
                "BACK TO MENU",
                Modifier.fillMaxWidth(),
                MenuButtonBlue,
                onBack
            )
        }
    }
}

@Composable
fun SettingsTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .then(
                if (selected) Modifier.shadow(4.dp, RoundedCornerShape(14.dp))
                else Modifier
            )
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) MenuButtonBlue else TranslucentDark)
            .clickable {
                FretzSound.play()
                onClick()
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SettingLabel(label: String) {
    Text(
        label,
        color = Color.White,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
fun SettingDescription(description: String) {
    Spacer(Modifier.height(4.dp))
    Text(
        description,
        color = Color(0xFFCCCCCC),
        fontSize = 12.sp
    )
}

// INFORMATION SCREEN

@Composable
fun InfoScreen(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(PinkGradientStart, PurpleGradientEnd)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
        ) {
            Text(
                title,
                color = MenuTextDark,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif
            )

            Spacer(Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(TranslucentDark)
                    .padding(20.dp),
                content = content
            )

            Spacer(Modifier.height(16.dp))

            MenuButton(
                "BACK TO MENU",
                Modifier.fillMaxWidth(),
                MenuButtonBlue,
                onBack
            )
        }
    }
}

@Composable
fun FaqItem(question: String, answer: String) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(
            question,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )

        Spacer(Modifier.height(4.dp))

        Text(
            answer,
            color = Color(0xFFCCCCCC),
            fontSize = 13.sp
        )
    }
}

class GamepadHitboxTracker {
    var dpadRect by mutableStateOf(Rect.Zero)
    var ltRect by mutableStateOf(Rect.Zero)
    var lbRect by mutableStateOf(Rect.Zero)
    var rtRect by mutableStateOf(Rect.Zero)
    var rbRect by mutableStateOf(Rect.Zero)
    var abxyRect by mutableStateOf(Rect.Zero)
    var closeRect by mutableStateOf(Rect.Zero)
    var viewRect by mutableStateOf(Rect.Zero)
    var homeRect by mutableStateOf(Rect.Zero)
    var menuRect by mutableStateOf(Rect.Zero)
    var l3Rect by mutableStateOf(Rect.Zero)
    var r3Rect by mutableStateOf(Rect.Zero)

    fun hasClusterOverlap(): Boolean {
        val leftMaxX = listOf(dpadRect, ltRect, lbRect)
            .filter { it.width > 0f && it.height > 0f }
            .maxOfOrNull { it.right } ?: 0f
        val rightMinX = listOf(abxyRect, rtRect, rbRect)
            .filter { it.width > 0f && it.height > 0f }
            .minOfOrNull { it.left } ?: 0f
        return leftMaxX > 0f && rightMinX > 0f && leftMaxX >= rightMinX
    }

    fun isExcludedForStick(isLeft: Boolean, rootPos: Offset): Boolean {
        val sideRects = if (isLeft) {
            listOf(dpadRect, ltRect, lbRect)
        } else {
            listOf(abxyRect, rtRect, rbRect)
        }
        val centerRects = listOf(closeRect, viewRect, homeRect, menuRect, l3Rect, r3Rect)
        return (sideRects + centerRects).any { rect ->
            rect.width > 0f && rect.height > 0f && rect.contains(rootPos)
        }
    }
}

class DynamicStickState {
    var position by mutableStateOf(Offset.Zero)
    var dynamicOffset by mutableStateOf(Offset.Zero)
    var isTouching by mutableStateOf(false)
    var restingCenterInRoot by mutableStateOf(Offset.Zero)

    fun reset() {
        isTouching = false
        position = Offset.Zero
        dynamicOffset = Offset.Zero
    }
}

private fun Modifier.trackHitbox(
    rootCoordinates: LayoutCoordinates?,
    onRectChanged: (Rect) -> Unit
): Modifier = this.onGloballyPositioned { coords ->
    if (!coords.isAttached) return@onGloballyPositioned
    val rect = if (rootCoordinates != null && rootCoordinates.isAttached) {
        try {
            rootCoordinates.localBoundingBoxOf(coords, clipBounds = false)
        } catch (_: Exception) {
            val p = coords.positionInRoot()
            Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
        }
    } else {
        val p = coords.positionInRoot()
        Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
    }
    onRectChanged(rect)
}

private fun sendJoystickMessage(stickId: String, normX: Float, normY: Float) {
    val xStr = String.format(java.util.Locale.US, "%.2f", normX.coerceIn(-1f, 1f))
    val yStr = String.format(java.util.Locale.US, "%.2f", normY.coerceIn(-1f, 1f))
    GamepadTransport.sendMessage("JOYSTICK:$stickId:X:$xStr:Y:$yStr")
}

// CONTROLLER SCREEN

@Composable
fun ControllerScreen(
    layoutState: GamepadLayoutState = GamepadLayoutState(),
    onMenu: () -> Unit
) {
    val hitboxTracker = remember { GamepadHitboxTracker() }
    val leftStickState = remember { DynamicStickState() }
    val rightStickState = remember { DynamicStickState() }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val cfgLStick = layoutState.getConfig("LEFT_JOYSTICK")
    val cfgRStick = layoutState.getConfig("RIGHT_JOYSTICK")
    val isDynamicMode = layoutState.joystickMode == "DYNAMIC"

    LaunchedEffect(layoutState.joystickMode) {
        leftStickState.reset()
        rightStickState.reset()
        sendJoystickMessage("LEFT", 0f, 0f)
        sendJoystickMessage("RIGHT", 0f, 0f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) rootCoordinates = coords
            }
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(PinkGradientStart, PurpleGradientEnd)
                )
            )
    ) {
        // Full-half dynamic joystick touch regions sit behind all buttons/controls
        // so touches anywhere in each half activate the stick without stealing button taps.
        if (isDynamicMode) {
            Row(modifier = Modifier.fillMaxSize()) {
                DynamicJoystickTouchZone(
                    stickId = "LEFT",
                    stickState = leftStickState,
                    scale = cfgLStick.scale,
                    hitboxes = hitboxTracker,
                    rootCoordinates = rootCoordinates,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                DynamicJoystickTouchZone(
                    stickId = "RIGHT",
                    stickState = rightStickState,
                    scale = cfgRStick.scale,
                    hitboxes = hitboxTracker,
                    rootCoordinates = rootCoordinates,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .alpha(layoutState.opacity)
        ) {
            // --- Top Controls: Shoulders & System ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Left Shoulders: LT & LB
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cfgLT = layoutState.getConfig("LT")
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(cfgLT.offset.x.roundToInt(), cfgLT.offset.y.roundToInt()) }
                            .scale(cfgLT.scale)
                            .onGloballyPositioned { coords ->
                                rootCoordinates?.let { root ->
                                    try {
                                        hitboxTracker.ltRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                    } catch (_: Exception) {
                                        val p = coords.positionInRoot()
                                        hitboxTracker.ltRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                    }
                                } ?: run {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.ltRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            }
                    ) {
                        CircularGameButton(
                            label = "LT",
                            size = 52.dp,
                            fontSize = 14.sp,
                            onPressChange = { isDown ->
                                if (isDown) GamepadTransport.sendMessage("BUTTON:LT:DOWN")
                                else GamepadTransport.sendMessage("BUTTON:LT:UP")
                            }
                        )
                    }
                    val cfgLB = layoutState.getConfig("LB")
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(cfgLB.offset.x.roundToInt(), cfgLB.offset.y.roundToInt()) }
                            .scale(cfgLB.scale)
                            .onGloballyPositioned { coords ->
                                rootCoordinates?.let { root ->
                                    try {
                                        hitboxTracker.lbRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                    } catch (_: Exception) {
                                        val p = coords.positionInRoot()
                                        hitboxTracker.lbRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                    }
                                } ?: run {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.lbRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            }
                    ) {
                        CircularGameButton(
                            label = "LB",
                            size = 44.dp,
                            fontSize = 12.sp,
                            onPressChange = { isDown ->
                                if (isDown) GamepadTransport.sendMessage("BUTTON:LB:DOWN")
                                else GamepadTransport.sendMessage("BUTTON:LB:UP")
                            }
                        )
                    }
                }

                // Top Center System Controls
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    var isConnected by remember { mutableStateOf(GamepadTransport.isConnected) }

                    DisposableEffect(Unit) {
                        GamepadTransport.setConnectionListener { connected ->
                            isConnected = connected
                        }
                        onDispose {
                            GamepadTransport.setConnectionListener(null)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isConnected) Color(0xFF42A66A).copy(alpha = 0.25f) else Color(0xFFFFB74D).copy(alpha = 0.25f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (isConnected) "CONNECTED" else "DISCONNECTED",
                            color = if (isConnected) Color(0xFF42A66A) else Color(0xFFFFB74D),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val cfgClose = layoutState.getConfig("CLOSE")
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(cfgClose.offset.x.roundToInt(), cfgClose.offset.y.roundToInt()) }
                            .scale(cfgClose.scale)
                            .trackHitbox(rootCoordinates) { hitboxTracker.closeRect = it }
                            .size(32.dp)
                            .shadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(TranslucentDark)
                            .clickable { FretzSound.play(); onMenu() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("\u2715", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val cfgView = layoutState.getConfig("VIEW")
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(cfgView.offset.x.roundToInt(), cfgView.offset.y.roundToInt()) }
                                .scale(cfgView.scale)
                                .trackHitbox(rootCoordinates) { hitboxTracker.viewRect = it }
                        ) {
                            CircularGameButton(
                                label = "\u29C9",
                                size = 36.dp,
                                fontSize = 13.sp,
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:SELECT:DOWN")
                                        GamepadTransport.sendMessage("BUTTON:VIEW:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:SELECT:UP")
                                        GamepadTransport.sendMessage("BUTTON:VIEW:UP")
                                    }
                                }
                            )
                        }
                        val cfgHome = layoutState.getConfig("HOME")
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(cfgHome.offset.x.roundToInt(), cfgHome.offset.y.roundToInt()) }
                                .scale(cfgHome.scale)
                                .trackHitbox(rootCoordinates) { hitboxTracker.homeRect = it }
                        ) {
                            CircularGameButton(
                                label = "2",
                                size = 36.dp,
                                fontSize = 13.sp,
                                onPressChange = { isDown ->
                                    if (isDown) GamepadTransport.sendMessage("BUTTON:HOME:DOWN")
                                    else GamepadTransport.sendMessage("BUTTON:HOME:UP")
                                }
                            )
                        }
                        val cfgMenu = layoutState.getConfig("MENU")
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(cfgMenu.offset.x.roundToInt(), cfgMenu.offset.y.roundToInt()) }
                                .scale(cfgMenu.scale)
                                .trackHitbox(rootCoordinates) { hitboxTracker.menuRect = it }
                        ) {
                            CircularGameButton(
                                label = "\u2261",
                                size = 36.dp,
                                fontSize = 13.sp,
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:START:DOWN")
                                        GamepadTransport.sendMessage("BUTTON:MENU:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:START:UP")
                                        GamepadTransport.sendMessage("BUTTON:MENU:UP")
                                    }
                                }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val cfgL3 = layoutState.getConfig("L3")
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(cfgL3.offset.x.roundToInt(), cfgL3.offset.y.roundToInt()) }
                                .scale(cfgL3.scale)
                                .trackHitbox(rootCoordinates) { hitboxTracker.l3Rect = it }
                        ) {
                            CircularGameButton(
                                label = "L-Stick",
                                size = 36.dp,
                                fontSize = 8.sp,
                                onPressChange = { isDown ->
                                    if (isDown) GamepadTransport.sendMessage("BUTTON:L3:DOWN")
                                    else GamepadTransport.sendMessage("BUTTON:L3:UP")
                                }
                            )
                        }
                        val cfgR3 = layoutState.getConfig("R3")
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(cfgR3.offset.x.roundToInt(), cfgR3.offset.y.roundToInt()) }
                                .scale(cfgR3.scale)
                                .trackHitbox(rootCoordinates) { hitboxTracker.r3Rect = it }
                        ) {
                            CircularGameButton(
                                label = "R-Stick",
                                size = 36.dp,
                                fontSize = 8.sp,
                                onPressChange = { isDown ->
                                    if (isDown) GamepadTransport.sendMessage("BUTTON:R3:DOWN")
                                    else GamepadTransport.sendMessage("BUTTON:R3:UP")
                                }
                            )
                        }
                    }
                }

                // Right Shoulders: RB & RT
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cfgRB = layoutState.getConfig("RB")
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(cfgRB.offset.x.roundToInt(), cfgRB.offset.y.roundToInt()) }
                            .scale(cfgRB.scale)
                            .onGloballyPositioned { coords ->
                                rootCoordinates?.let { root ->
                                    try {
                                        hitboxTracker.rbRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                    } catch (_: Exception) {
                                        val p = coords.positionInRoot()
                                        hitboxTracker.rbRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                    }
                                } ?: run {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.rbRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            }
                    ) {
                        CircularGameButton(
                            label = "RB",
                            size = 44.dp,
                            fontSize = 12.sp,
                            onPressChange = { isDown ->
                                if (isDown) GamepadTransport.sendMessage("BUTTON:RB:DOWN")
                                else GamepadTransport.sendMessage("BUTTON:RB:UP")
                            }
                        )
                    }
                    val cfgRT = layoutState.getConfig("RT")
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(cfgRT.offset.x.roundToInt(), cfgRT.offset.y.roundToInt()) }
                            .scale(cfgRT.scale)
                            .onGloballyPositioned { coords ->
                                rootCoordinates?.let { root ->
                                    try {
                                        hitboxTracker.rtRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                    } catch (_: Exception) {
                                        val p = coords.positionInRoot()
                                        hitboxTracker.rtRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                    }
                                } ?: run {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.rtRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            }
                    ) {
                        CircularGameButton(
                            label = "RT",
                            size = 52.dp,
                            fontSize = 14.sp,
                            onPressChange = { isDown ->
                                if (isDown) GamepadTransport.sendMessage("BUTTON:RT:DOWN")
                                else GamepadTransport.sendMessage("BUTTON:RT:UP")
                            }
                        )
                    }
                }
            }

            // --- Bottom Row Controls: D-Pad, Left Joystick, Right Joystick, ABXY ---
            Box(modifier = Modifier.fillMaxSize()) {
                // 1. D-Pad
                val cfgDPad = layoutState.getConfig("DPAD")
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 6.dp)
                        .offset { IntOffset(cfgDPad.offset.x.roundToInt(), cfgDPad.offset.y.roundToInt()) }
                        .scale(cfgDPad.scale)
                        .onGloballyPositioned { coords ->
                            rootCoordinates?.let { root ->
                                try {
                                    hitboxTracker.dpadRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                } catch (_: Exception) {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.dpadRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            } ?: run {
                                val p = coords.positionInRoot()
                                hitboxTracker.dpadRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            }
                        }
                ) {
                    GamepadDPad()
                }

                // 2. Left Joystick
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp, end = 160.dp)
                        .offset { IntOffset(cfgLStick.offset.x.roundToInt(), cfgLStick.offset.y.roundToInt()) }
                        .onGloballyPositioned { coords ->
                            if (!coords.isAttached) return@onGloballyPositioned
                            val rect = if (rootCoordinates != null && rootCoordinates!!.isAttached) {
                                try {
                                    rootCoordinates!!.localBoundingBoxOf(coords, clipBounds = false)
                                } catch (_: Exception) {
                                    val p = coords.positionInRoot()
                                    Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            } else {
                                val p = coords.positionInRoot()
                                Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            }
                            leftStickState.restingCenterInRoot = rect.center
                        }
                ) {
                    GamepadJoystick(
                        stickId = "LEFT",
                        joystickMode = layoutState.joystickMode,
                        scale = cfgLStick.scale,
                        dynamicState = leftStickState
                    )
                }

                // 3. Right Joystick
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp, start = 160.dp)
                        .offset { IntOffset(cfgRStick.offset.x.roundToInt(), cfgRStick.offset.y.roundToInt()) }
                        .onGloballyPositioned { coords ->
                            if (!coords.isAttached) return@onGloballyPositioned
                            val rect = if (rootCoordinates != null && rootCoordinates!!.isAttached) {
                                try {
                                    rootCoordinates!!.localBoundingBoxOf(coords, clipBounds = false)
                                } catch (_: Exception) {
                                    val p = coords.positionInRoot()
                                    Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            } else {
                                val p = coords.positionInRoot()
                                Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            }
                            rightStickState.restingCenterInRoot = rect.center
                        }
                ) {
                    GamepadJoystick(
                        stickId = "RIGHT",
                        joystickMode = layoutState.joystickMode,
                        scale = cfgRStick.scale,
                        dynamicState = rightStickState
                    )
                }

                // 4. ABXY Buttons
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 6.dp)
                        .onGloballyPositioned { coords ->
                            rootCoordinates?.let { root ->
                                try {
                                    hitboxTracker.abxyRect = root.localBoundingBoxOf(coords, clipBounds = true)
                                } catch (_: Exception) {
                                    val p = coords.positionInRoot()
                                    hitboxTracker.abxyRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                                }
                            } ?: run {
                                val p = coords.positionInRoot()
                                hitboxTracker.abxyRect = Rect(p.x, p.y, p.x + coords.size.width, p.y + coords.size.height)
                            }
                        }
                ) {
                    Box(modifier = Modifier.size(130.dp)) {
                        val cfgY = layoutState.getConfig("Y")
                        Box(modifier = Modifier.align(Alignment.TopCenter).offset { IntOffset(cfgY.offset.x.roundToInt(), cfgY.offset.y.roundToInt()) }.scale(cfgY.scale)) {
                            CircularGameButton(
                                label = "Y",
                                size = 42.dp,
                                fontSize = 16.sp,
                                color = Color(0xFFE0B83F),
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:Y:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:Y:UP")
                                    }
                                }
                            )
                        }
                        val cfgX = layoutState.getConfig("X")
                        Box(modifier = Modifier.align(Alignment.CenterStart).offset { IntOffset(cfgX.offset.x.roundToInt(), cfgX.offset.y.roundToInt()) }.scale(cfgX.scale)) {
                            CircularGameButton(
                                label = "X",
                                size = 42.dp,
                                fontSize = 16.sp,
                                color = Color(0xFF4285F4),
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:X:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:X:UP")
                                    }
                                }
                            )
                        }
                        val cfgB = layoutState.getConfig("B")
                        Box(modifier = Modifier.align(Alignment.CenterEnd).offset { IntOffset(cfgB.offset.x.roundToInt(), cfgB.offset.y.roundToInt()) }.scale(cfgB.scale)) {
                            CircularGameButton(
                                label = "B",
                                size = 42.dp,
                                fontSize = 16.sp,
                                color = Color(0xFFE05252),
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:B:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:B:UP")
                                    }
                                }
                            )
                        }
                        val cfgA = layoutState.getConfig("A")
                        Box(modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(cfgA.offset.x.roundToInt(), cfgA.offset.y.roundToInt()) }.scale(cfgA.scale)) {
                            CircularGameButton(
                                label = "A",
                                size = 42.dp,
                                fontSize = 16.sp,
                                color = Color(0xFF42A66A),
                                onPressChange = { isDown ->
                                    if (isDown) {
                                        GamepadTransport.sendMessage("BUTTON:A:DOWN")
                                    } else {
                                        GamepadTransport.sendMessage("BUTTON:A:UP")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

// LAYOUT CUSTOMIZER SCREEN

@Composable
fun LayoutCustomizerScreen(
    currentLayout: GamepadLayoutState,
    onSaveLayout: (GamepadLayoutState) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    var opacity by remember { mutableFloatStateOf(currentLayout.opacity) }
    var joystickMode by remember { mutableStateOf(currentLayout.joystickMode) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var buttonConfigs by remember { mutableStateOf(currentLayout.buttonConfigs) }

    var isWindowCollapsed by remember { mutableStateOf(false) }
    var windowOffset by remember { mutableStateOf(Offset.Zero) }

    fun getConfig(id: String): SingleButtonConfig = buttonConfigs[id] ?: SingleButtonConfig()

    fun updateConfig(id: String, transform: (SingleButtonConfig) -> SingleButtonConfig) {
        val cur = getConfig(id)
        buttonConfigs = buttonConfigs + (id to transform(cur))
    }

    val selectedConfig = selectedId?.let { getConfig(it) } ?: SingleButtonConfig()

    var showResetDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSavedMessage by remember { mutableStateOf(false) }

    BackHandler {
        showExitDialog = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(PinkGradientStart, PurpleGradientEnd)
                )
            )
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        // --- GAMEPAD BUTTONS UNDERNEATH (Draggable & Scalable, Uninteractable during customization) ---
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(opacity)
        ) {
            // Top Controls: Shoulders & System
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Left Shoulders: LT & LB
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomizerDraggableItem("LT", { selectedId = "LT" }, { dr -> updateConfig("LT") { it.copy(offset = it.offset + dr) } }, getConfig("LT")) {
                        CircularGameButton("LT", size = 52.dp, fontSize = 14.sp, isSelected = selectedId == "LT", isCustomizing = true)
                    }
                    CustomizerDraggableItem("LB", { selectedId = "LB" }, { dr -> updateConfig("LB") { it.copy(offset = it.offset + dr) } }, getConfig("LB")) {
                        CircularGameButton("LB", size = 44.dp, fontSize = 12.sp, isSelected = selectedId == "LB", isCustomizing = true)
                    }
                }

                // Top Center System Controls
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CustomizerDraggableItem("CLOSE", { selectedId = "CLOSE" }, { dr -> updateConfig("CLOSE") { it.copy(offset = it.offset + dr) } }, getConfig("CLOSE")) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .shadow(4.dp, CircleShape)
                                .then(if (selectedId == "CLOSE") Modifier.border(3.5.dp, Color.White, CircleShape) else Modifier)
                                .clip(CircleShape)
                                .background(TranslucentDark),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("\u2715", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomizerDraggableItem("VIEW", { selectedId = "VIEW" }, { dr -> updateConfig("VIEW") { it.copy(offset = it.offset + dr) } }, getConfig("VIEW")) {
                            CircularGameButton("\u29C9", size = 36.dp, fontSize = 13.sp, isSelected = selectedId == "VIEW", isCustomizing = true)
                        }
                        CustomizerDraggableItem("HOME", { selectedId = "HOME" }, { dr -> updateConfig("HOME") { it.copy(offset = it.offset + dr) } }, getConfig("HOME")) {
                            CircularGameButton("2", size = 36.dp, fontSize = 13.sp, isSelected = selectedId == "HOME", isCustomizing = true)
                        }
                        CustomizerDraggableItem("MENU", { selectedId = "MENU" }, { dr -> updateConfig("MENU") { it.copy(offset = it.offset + dr) } }, getConfig("MENU")) {
                            CircularGameButton("\u2261", size = 36.dp, fontSize = 13.sp, isSelected = selectedId == "MENU", isCustomizing = true)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CustomizerDraggableItem("L3", { selectedId = "L3" }, { dr -> updateConfig("L3") { it.copy(offset = it.offset + dr) } }, getConfig("L3")) {
                            CircularGameButton("L-Stick", size = 36.dp, fontSize = 8.sp, isSelected = selectedId == "L3", isCustomizing = true)
                        }
                        CustomizerDraggableItem("R3", { selectedId = "R3" }, { dr -> updateConfig("R3") { it.copy(offset = it.offset + dr) } }, getConfig("R3")) {
                            CircularGameButton("R-Stick", size = 36.dp, fontSize = 8.sp, isSelected = selectedId == "R3", isCustomizing = true)
                        }
                    }
                }

                // Right Shoulders: RB & RT
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomizerDraggableItem("RB", { selectedId = "RB" }, { dr -> updateConfig("RB") { it.copy(offset = it.offset + dr) } }, getConfig("RB")) {
                        CircularGameButton("RB", size = 44.dp, fontSize = 12.sp, isSelected = selectedId == "RB", isCustomizing = true)
                    }
                    CustomizerDraggableItem("RT", { selectedId = "RT" }, { dr -> updateConfig("RT") { it.copy(offset = it.offset + dr) } }, getConfig("RT")) {
                        CircularGameButton("RT", size = 52.dp, fontSize = 14.sp, isSelected = selectedId == "RT", isCustomizing = true)
                    }
                }
            }

            // Bottom Row Controls: D-Pad, Left Joystick, Right Joystick, ABXY
            Box(modifier = Modifier.fillMaxSize()) {
                // 1. D-Pad
                CustomizerDraggableItem("DPAD", { selectedId = "DPAD" }, { dr -> updateConfig("DPAD") { it.copy(offset = it.offset + dr) } }, getConfig("DPAD"),
                    modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp)
                ) {
                    GamepadDPad(isSelected = selectedId == "DPAD", isCustomizing = true, onClick = { selectedId = "DPAD" })
                }

                // 2. Left Joystick (Movable individually)
                CustomizerDraggableItem("LEFT_JOYSTICK", { selectedId = "LEFT_JOYSTICK" }, { dr -> updateConfig("LEFT_JOYSTICK") { it.copy(offset = it.offset + dr) } }, getConfig("LEFT_JOYSTICK"),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp, end = 160.dp)
                ) {
                    GamepadJoystick(stickId = "LEFT", joystickMode = joystickMode, isSelected = selectedId == "LEFT_JOYSTICK", isCustomizing = true, onClick = { selectedId = "LEFT_JOYSTICK" })
                }

                // 3. Right Joystick (Movable individually)
                CustomizerDraggableItem("RIGHT_JOYSTICK", { selectedId = "RIGHT_JOYSTICK" }, { dr -> updateConfig("RIGHT_JOYSTICK") { it.copy(offset = it.offset + dr) } }, getConfig("RIGHT_JOYSTICK"),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp, start = 160.dp)
                ) {
                    GamepadJoystick(stickId = "RIGHT", joystickMode = joystickMode, isSelected = selectedId == "RIGHT_JOYSTICK", isCustomizing = true, onClick = { selectedId = "RIGHT_JOYSTICK" })
                }

                // 4. ABXY Buttons (Movable individually)
                Box(modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp)) {
                    Box(modifier = Modifier.size(130.dp)) {
                        CustomizerDraggableItem("Y", { selectedId = "Y" }, { dr -> updateConfig("Y") { it.copy(offset = it.offset + dr) } }, getConfig("Y"),
                            modifier = Modifier.align(Alignment.TopCenter)
                        ) {
                            CircularGameButton("Y", size = 42.dp, fontSize = 16.sp, color = Color(0xFFE0B83F), isSelected = selectedId == "Y", isCustomizing = true)
                        }

                        CustomizerDraggableItem("X", { selectedId = "X" }, { dr -> updateConfig("X") { it.copy(offset = it.offset + dr) } }, getConfig("X"),
                            modifier = Modifier.align(Alignment.CenterStart)
                        ) {
                            CircularGameButton("X", size = 42.dp, fontSize = 16.sp, color = Color(0xFF4285F4), isSelected = selectedId == "X", isCustomizing = true)
                        }

                        CustomizerDraggableItem("B", { selectedId = "B" }, { dr -> updateConfig("B") { it.copy(offset = it.offset + dr) } }, getConfig("B"),
                            modifier = Modifier.align(Alignment.CenterEnd)
                        ) {
                            CircularGameButton("B", size = 42.dp, fontSize = 16.sp, color = Color(0xFFE05252), isSelected = selectedId == "B", isCustomizing = true)
                        }

                        CustomizerDraggableItem("A", { selectedId = "A" }, { dr -> updateConfig("A") { it.copy(offset = it.offset + dr) } }, getConfig("A"),
                            modifier = Modifier.align(Alignment.BottomCenter)
                        ) {
                            CircularGameButton("A", size = 42.dp, fontSize = 16.sp, color = Color(0xFF42A66A), isSelected = selectedId == "A", isCustomizing = true)
                        }
                    }
                }
            }
        }

        // --- MOVEABLE & COLLAPSIBLE OVERLAY CONTROL WINDOW ---
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(windowOffset.x.roundToInt(), windowOffset.y.roundToInt()) }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (!isWindowCollapsed) {
                    Column(
                        modifier = Modifier
                            .width(360.dp)
                            .shadow(8.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xEE10141D))
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    windowOffset += dragAmount
                                }
                            }
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("\u22EE\u22EE Drag Window", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (selectedId != null) "Editing: ${idDisplayName(selectedId!!)}" else "Tap button to customize",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        // Size Bar for Currently Selected Button (25% - 100%)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Size: ${(selectedConfig.scale * 100).toInt()}%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(76.dp)
                            )

                            Slider(
                                value = selectedConfig.scale,
                                onValueChange = { newScale ->
                                    selectedId?.let { id ->
                                        updateConfig(id) { it.copy(scale = newScale) }
                                        showSavedMessage = false
                                    }
                                },
                                valueRange = 0.25f..1.75f,
                                enabled = selectedId != null,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Opacity Bar for Gamepad (25% - 100%)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Opacity: ${(opacity * 100).toInt()}%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(76.dp)
                            )

                            Slider(
                                value = opacity,
                                onValueChange = {
                                    opacity = it
                                    showSavedMessage = false
                                },
                                valueRange = 0.25f..1.0f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        // Analog Stick Mode Selector (Static vs Dynamic)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Stick Mode:",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(76.dp)
                            )

                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (joystickMode == "STATIC") Color(0xFF0D47A1) else Color(0xFF263238))
                                        .clickable {
                                            FretzSound.play()
                                            joystickMode = "STATIC"
                                            showSavedMessage = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Static", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (joystickMode == "DYNAMIC") Color(0xFF0D47A1) else Color(0xFF263238))
                                        .clickable {
                                            FretzSound.play()
                                            joystickMode = "DYNAMIC"
                                            showSavedMessage = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("Dynamic", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        // Bottom 3 Action Buttons: Save, Reset, Exit
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Save Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .shadow(4.dp, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF42A66A))
                                    .clickable {
                                        FretzSound.play()
                                        val newState = GamepadLayoutState(
                                            opacity = opacity,
                                            joystickMode = joystickMode,
                                            buttonConfigs = buttonConfigs
                                        )
                                        GamepadStorage.saveLayout(context, newState)
                                        onSaveLayout(newState)
                                        showSavedMessage = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Save", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }

                            // Reset Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .shadow(4.dp, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFFF9800))
                                    .clickable {
                                        FretzSound.play()
                                        showResetDialog = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Reset", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }

                            // Exit Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .shadow(4.dp, RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFE52C2C))
                                    .clickable {
                                        FretzSound.play()
                                        showExitDialog = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Exit", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        if (showSavedMessage) {
                            Spacer(Modifier.height(6.dp))
                            Text("Layout saved successfully!", color = Color(0xFF42A66A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    // Collapsed Mini Banner
                    Box(
                        modifier = Modifier
                            .shadow(6.dp, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xEE10141D))
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    windowOffset += dragAmount
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedId != null) "Editing: ${idDisplayName(selectedId!!)}" else "Layout Customizer (Collapsed)",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                // Toggle Arrow Button Under the Window
                Box(
                    modifier = Modifier
                        .size(width = 48.dp, height = 24.dp)
                        .shadow(4.dp, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xEE10141D))
                        .clickable {
                            FretzSound.play()
                            isWindowCollapsed = !isWindowCollapsed
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isWindowCollapsed) "\u25BC" else "\u25B2",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // --- RESET CONFIRMATION DIALOG ---
        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                title = { Text("Reset Layout?", fontWeight = FontWeight.Bold) },
                text = { Text("Are you sure you want to reset all button positions, sizes, and opacity back to default?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            FretzSound.play()
                            opacity = 1.0f
                            buttonConfigs = emptyMap()
                            selectedId = null
                            val defaultState = GamepadLayoutState()
                            GamepadStorage.saveLayout(context, defaultState)
                            onSaveLayout(defaultState)
                            showSavedMessage = false
                            showResetDialog = false
                        }
                    ) {
                        Text("Reset", color = Color(0xFFE52C2C), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // --- EXIT CONFIRMATION DIALOG ---
        if (showExitDialog) {
            AlertDialog(
                onDismissRequest = { showExitDialog = false },
                title = { Text("Exit Customization?", fontWeight = FontWeight.Bold) },
                text = { Text("Any unsaved changes will be lost. Are you sure you want to exit?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            FretzSound.play()
                            showExitDialog = false
                            onExit()
                        }
                    ) {
                        Text("Exit", color = Color(0xFFE52C2C), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExitDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun CustomizerDraggableItem(
    id: String,
    onSelect: () -> Unit,
    onDrag: (Offset) -> Unit,
    config: SingleButtonConfig,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .offset { IntOffset(config.offset.x.roundToInt(), config.offset.y.roundToInt()) }
            .scale(config.scale)
            .pointerInput(id) {
                detectDragGestures(onDragStart = { onSelect() }) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount)
                }
            }
            .clickable { onSelect() }
    ) {
        content()
    }
}

@Composable
fun CircularGameButton(
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    color: Color = MenuButtonBlue,
    textColor: Color = Color.White,
    isSelected: Boolean = false,
    isCustomizing: Boolean = false,
    onClick: () -> Unit = {},
    onPressChange: ((Boolean) -> Unit)? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .shadow(4.dp, CircleShape)
            .then(
                if (isSelected) Modifier.border(3.5.dp, Color.White, CircleShape)
                else Modifier
            )
            .clip(CircleShape)
            .background(color)
            .then(
                if (!isCustomizing) {
                    Modifier.pointerInput(label) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            FretzSound.play()
                            onPressChange?.invoke(true)
                            onClick()
                            down.consume()
                            val up = waitForUpOrCancellation()
                            onPressChange?.invoke(false)
                            up?.consume()
                        }
                    }
                } else {
                    Modifier.clickable { onClick() }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun GamepadDPad(
    isSelected: Boolean = false,
    isCustomizing: Boolean = false,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .size(130.dp)
            .then(
                if (isSelected) Modifier.border(3.5.dp, Color.White, RoundedCornerShape(14.dp))
                else Modifier
            )
            .clickable {
                if (isCustomizing) onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        // Vertical Arm of the D-Pad Cross
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(130.dp)
                .shadow(4.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(MenuButtonBlue)
        )

        // Horizontal Arm of the D-Pad Cross
        Box(
            modifier = Modifier
                .width(130.dp)
                .height(44.dp)
                .shadow(4.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(MenuButtonBlue)
        )

        // Center Overlay to seamlessly connect cross intersection
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(MenuButtonBlue)
        )

        // --- Interactive Arrow Buttons ---
        // Up Arrow
        Box(
            modifier = Modifier
                .size(44.dp)
                .align(Alignment.TopCenter)
                .then(
                    if (!isCustomizing) {
                        Modifier.pointerInput("DPAD_UP") {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                FretzSound.play()
                                GamepadTransport.sendMessage("DPAD:UP:DOWN")
                                down.consume()
                                val up = waitForUpOrCancellation()
                                GamepadTransport.sendMessage("DPAD:UP:UP")
                                up?.consume()
                            }
                        }
                    } else {
                        Modifier.clickable { onClick() }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("\u25B2", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }

        // Down Arrow
        Box(
            modifier = Modifier
                .size(44.dp)
                .align(Alignment.BottomCenter)
                .then(
                    if (!isCustomizing) {
                        Modifier.pointerInput("DPAD_DOWN") {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                FretzSound.play()
                                GamepadTransport.sendMessage("DPAD:DOWN:DOWN")
                                down.consume()
                                val up = waitForUpOrCancellation()
                                GamepadTransport.sendMessage("DPAD:DOWN:UP")
                                up?.consume()
                            }
                        }
                    } else {
                        Modifier.clickable { onClick() }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("\u25BC", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }

        // Left Arrow
        Box(
            modifier = Modifier
                .size(44.dp)
                .align(Alignment.CenterStart)
                .then(
                    if (!isCustomizing) {
                        Modifier.pointerInput("DPAD_LEFT") {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                FretzSound.play()
                                GamepadTransport.sendMessage("DPAD:LEFT:DOWN")
                                down.consume()
                                val up = waitForUpOrCancellation()
                                GamepadTransport.sendMessage("DPAD:LEFT:UP")
                                up?.consume()
                            }
                        }
                    } else {
                        Modifier.clickable { onClick() }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("\u25C4", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }

        // Right Arrow
        Box(
            modifier = Modifier
                .size(44.dp)
                .align(Alignment.CenterEnd)
                .then(
                    if (!isCustomizing) {
                        Modifier.pointerInput("DPAD_RIGHT") {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                FretzSound.play()
                                GamepadTransport.sendMessage("DPAD:RIGHT:DOWN")
                                down.consume()
                                val up = waitForUpOrCancellation()
                                GamepadTransport.sendMessage("DPAD:RIGHT:UP")
                                up?.consume()
                            }
                        }
                    } else {
                        Modifier.clickable { onClick() }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("\u25BA", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun DynamicJoystickTouchZone(
    stickId: String,
    stickState: DynamicStickState,
    scale: Float,
    hitboxes: GamepadHitboxTracker,
    rootCoordinates: LayoutCoordinates?,
    modifier: Modifier = Modifier
) {
    val unscaledRadiusPx = with(LocalDensity.current) { 30.dp.toPx() }
    val currentScale by rememberUpdatedState(scale.coerceAtLeast(0.1f))
    val currentHitboxes by rememberUpdatedState(hitboxes)
    val currentRootCoords by rememberUpdatedState(rootCoordinates)
    var zoneCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentZoneCoords by rememberUpdatedState(zoneCoords)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) zoneCoords = coords
            }
            .pointerInput(stickId) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                    val isLeft = stickId == "LEFT"
                    val root = currentRootCoords
                    val zone = currentZoneCoords

                    val touchRootPos = if (root != null && zone != null && root.isAttached && zone.isAttached) {
                        try {
                            root.localPositionOf(zone, down.position)
                        } catch (_: Exception) {
                            down.position
                        }
                    } else {
                        down.position
                    }

                    // Disable dynamic sticks if left and right control clusters overlap
                    if (currentHitboxes.hasClusterOverlap()) {
                        return@awaitEachGesture
                    }

                    // Exclude buttons, D-Pad, shoulders, ABXY, and top-center system controls
                    if (currentHitboxes.isExcludedForStick(isLeft, touchRootPos)) {
                        return@awaitEachGesture
                    }

                    // Guard against touches crossing the screen midline
                    if (root != null && root.isAttached) {
                        val midX = root.size.width / 2f
                        if (isLeft && touchRootPos.x > midX) return@awaitEachGesture
                        if (!isLeft && touchRootPos.x < midX) return@awaitEachGesture
                    }

                    down.consume()
                    FretzSound.play()

                    val pointerId = down.id
                    val initialTouchPos = down.position
                    val restingCenter = stickState.restingCenterInRoot
                    val hasRestingCenter = restingCenter != Offset.Zero

                    stickState.isTouching = true
                    stickState.dynamicOffset = if (hasRestingCenter) {
                        touchRootPos - restingCenter
                    } else {
                        Offset.Zero
                    }
                    stickState.position = Offset.Zero
                    sendJoystickMessage(stickId, 0f, 0f)

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.find { it.id == pointerId }
                            if (change == null || !change.pressed) {
                                break
                            }
                            change.consume()

                            val activeScale = currentScale
                            val scaledRadius = unscaledRadiusPx * activeScale
                            val deltaRoot = change.position - initialTouchPos
                            val distance = sqrt(deltaRoot.x * deltaRoot.x + deltaRoot.y * deltaRoot.y)
                            val clampedRoot = if (distance > scaledRadius && distance > 0f) {
                                deltaRoot * (scaledRadius / distance)
                            } else {
                                deltaRoot
                            }

                            // Knob offset lives inside the scaled base layer, so divide by scale
                            // to track the finger 1:1 in screen pixels.
                            stickState.position = clampedRoot / activeScale

                            val normX = (clampedRoot.x / scaledRadius).coerceIn(-1f, 1f)
                            val normY = (clampedRoot.y / scaledRadius).coerceIn(-1f, 1f)
                            sendJoystickMessage(stickId, normX, normY)
                        }
                    } finally {
                        stickState.reset()
                        sendJoystickMessage(stickId, 0f, 0f)
                    }
                }
            }
    )
}

@Composable
fun GamepadJoystick(
    stickId: String = "LEFT",
    joystickMode: String = "STATIC",
    isSelected: Boolean = false,
    isCustomizing: Boolean = false,
    scale: Float = 1.0f,
    dynamicState: DynamicStickState? = null,
    onClick: () -> Unit = {}
) {
    var staticPosition by remember { mutableStateOf(Offset.Zero) }
    val unscaledRadiusPx = with(LocalDensity.current) { 30.dp.toPx() }
    val effectiveScale = scale.coerceAtLeast(0.1f)
    val labelText = if (stickId == "LEFT") "L" else "R"

    val isDynamicPlayMode = joystickMode == "DYNAMIC" && !isCustomizing
    val activePosition = if (isDynamicPlayMode && dynamicState != null) {
        dynamicState.position
    } else {
        staticPosition
    }
    val activeDynamicOffset = if (isDynamicPlayMode && dynamicState != null) {
        dynamicState.dynamicOffset
    } else {
        Offset.Zero
    }
    val activeIsTouching = isDynamicPlayMode && dynamicState != null && dynamicState.isTouching

    Box(
        modifier = Modifier
            .size(116.dp)
            .graphicsLayer {
                if (isDynamicPlayMode) {
                    translationX = activeDynamicOffset.x
                    translationY = activeDynamicOffset.y
                }
                scaleX = effectiveScale
                scaleY = effectiveScale
            }
            .then(
                if (isSelected) Modifier.border(4.dp, Color.White, CircleShape)
                else Modifier
            )
            .then(
                when {
                    isCustomizing -> Modifier.clickable { onClick() }
                    joystickMode == "STATIC" -> Modifier.pointerInput(stickId, joystickMode) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Main)
                            val boxCenter = Offset(size.width / 2f, size.height / 2f)
                            val baseRadius = size.width / 2f
                            val touchFromCenter = down.position - boxCenter
                            val touchDist = sqrt(
                                touchFromCenter.x * touchFromCenter.x + touchFromCenter.y * touchFromCenter.y
                            )
                            if (touchDist > baseRadius) {
                                return@awaitEachGesture
                            }

                            down.consume()
                            onClick()
                            FretzSound.play()

                            val pointerId = down.id
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.find { it.id == pointerId }
                                    if (change == null || !change.pressed) {
                                        break
                                    }
                                    change.consume()

                                    val delta = change.position - boxCenter
                                    val distance = sqrt(delta.x * delta.x + delta.y * delta.y)
                                    val clamped = if (distance > unscaledRadiusPx && distance > 0f) {
                                        delta * (unscaledRadiusPx / distance)
                                    } else {
                                        delta
                                    }
                                    staticPosition = clamped

                                    val normX = (clamped.x / unscaledRadiusPx).coerceIn(-1f, 1f)
                                    val normY = (clamped.y / unscaledRadiusPx).coerceIn(-1f, 1f)
                                    sendJoystickMessage(stickId, normX, normY)
                                }
                            } finally {
                                staticPosition = Offset.Zero
                                sendJoystickMessage(stickId, 0f, 0f)
                            }
                        }
                    }
                    else -> Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        // Base Circle Container
        Box(
            modifier = Modifier
                .size(116.dp)
                .alpha(if (joystickMode == "DYNAMIC" && !activeIsTouching) 0.35f else 1.0f)
                .shadow(4.dp, CircleShape)
                .background(MenuButtonBlue, CircleShape)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = labelText,
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            // Thumbstick Knob Container
            Box(
                modifier = Modifier
                    .offset { IntOffset(activePosition.x.roundToInt(), activePosition.y.roundToInt()) }
                    .size(56.dp)
                    .shadow(4.dp, CircleShape)
                    .background(Color(0xFFF0F4FF), CircleShape)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelText,
                    color = MenuButtonBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

