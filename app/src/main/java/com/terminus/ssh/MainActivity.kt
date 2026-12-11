package com.terminus.ssh

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.terminus.ssh.ui.TerminusViewModel
import com.terminus.ssh.ui.screens.HostsScreen
import com.terminus.ssh.ui.screens.SftpScreen
import com.terminus.ssh.ui.screens.SnippetsScreen
import com.terminus.ssh.ui.screens.TerminalScreen
import com.terminus.ssh.ui.screens.ToolsScreen
import com.terminus.ssh.ui.theme.TerminusColors
import com.terminus.ssh.ui.theme.TerminusTheme

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navTabs = listOf(
    NavTab("hosts", "Hosts", Icons.Rounded.Dns),
    NavTab("terminal", "Terminal", Icons.Rounded.Terminal),
    NavTab("sftp", "SFTP", Icons.Rounded.Folder),
    NavTab("snippets", "Snippets", Icons.Rounded.Code),
    NavTab("tools", "Tools", Icons.Rounded.Settings)
)

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TerminusTheme {
                TerminusApp(activity = this)
            }
        }
    }
}

@Composable
private fun TerminusApp(
    activity: FragmentActivity,
    viewModel: TerminusViewModel = viewModel()
) {
    val settings by viewModel.settings.collectAsState()
    val toastMsg by viewModel.toastMessage.collectAsState()
    val context = LocalContext.current

    var unlocked by remember { mutableStateOf(!settings.biometricLockEnabled) }

    fun triggerBiometric() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            unlocked = true
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Buka Terminus SSH Vault")
            .setSubtitle("Verifikasi sidik jari atau PIN perangkat")
            .setAllowedAuthenticators(authenticators)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(settings.biometricLockEnabled) {
        if (settings.biometricLockEnabled && !unlocked) {
            triggerBiometric()
        } else if (!settings.biometricLockEnabled) {
            unlocked = true
        }
    }

    LaunchedEffect(toastMsg) {
        toastMsg?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }

    if (!unlocked) {
        Box(
            modifier = Modifier.fillMaxSize().background(TerminusColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Lock, null, tint = TerminusColors.AccentCyan, modifier = Modifier.size(52.dp))
                Text("Terminus SSH Terkunci", color = TerminusColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Button(onClick = { triggerBiometric() }) { Text("Buka Kunci") }
            }
        }
        return
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0

    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = TerminusColors.Background,
        bottomBar = {
            if (!imeVisible) NavigationBar(containerColor = TerminusColors.Surface) {
                navTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = { navigateTo(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TerminusColors.AccentCyan,
                            selectedTextColor = TerminusColors.AccentCyan,
                            unselectedIconColor = TerminusColors.TextMuted,
                            unselectedTextColor = TerminusColors.TextMuted,
                            indicatorColor = TerminusColors.CardElevated
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "hosts",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("hosts") {
                HostsScreen(
                    viewModel = viewModel,
                    onConnectHost = { host ->
                        viewModel.openTerminalTab(host)
                        navigateTo("terminal")
                    },
                    onOpenSftp = { host ->
                        viewModel.selectSftpHost(host.id)
                        navigateTo("sftp")
                    },
                    onOpenTools = { navigateTo("tools") }
                )
            }
            composable("terminal") { TerminalScreen(viewModel = viewModel) }
            composable("sftp") { SftpScreen(viewModel = viewModel, onBack = { navigateTo("hosts") }) }
            composable("snippets") {
                SnippetsScreen(
                    viewModel = viewModel,
                    onBack = { navigateTo("hosts") },
                    onExecutedInTerminal = { navigateTo("terminal") }
                )
            }
            composable("tools") { ToolsScreen(viewModel = viewModel) }
        }
    }
}
