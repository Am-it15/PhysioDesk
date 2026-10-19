package com.example.physiodesk

import android.R.attr.type
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

// Navigation graph: launch -> onboarding -> auth (mobile, OTP) -> setup -> main (tabs + detail screens).

object Routes {
    const val LAUNCH = "launch"
    const val ONBOARDING = "onboarding"
    const val AUTH = "auth"
    const val MOBILE = "mobile"
    const val OTP = "otp/{mobile}"
    const val SETUP = "setup"
    const val MAIN = "main"
    const val HOME = "home"
    const val PATIENTS = "patients"
    const val PROFILE = "profile"
    const val NEW_VISIT = "new_visit?patientId={patientId}"
    const val VISIT = "visit/{id}"
    const val PAY = "pay/{id}"
    const val PATIENT = "patient/{id}"
    const val EDIT_PATIENT = "edit_patient/{id}"
    const val EDIT_PROFILE = "edit_profile"

    fun otp(mobile: String) = "otp/$mobile"
    fun newVisit(patientId: String? = null) = if (patientId == null) "new_visit" else "new_visit?patientId=$patientId"
    fun visit(id: String) = "visit/$id"
    fun pay(id: String) = "pay/$id"
    fun patient(id: String) = "patient/$id"
    fun editPatient(id: String) = "edit_patient/$id"
}

private data class NavTab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    NavTab(Routes.HOME, R.string.nav_home, Icons.Filled.Home),
    NavTab(Routes.PATIENTS, R.string.nav_patients, Icons.AutoMirrored.Filled.List),
    NavTab(Routes.PROFILE, R.string.nav_profile, Icons.Filled.AccountCircle),
)

/** Clears the back stack and opens [route]. */
private fun NavHostController.reset(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val inMain = entry?.destination?.parent?.route == Routes.MAIN
    val showTabs = route in tabs.map { it.route }
    val session by Supa.session.collectAsState()

    LaunchedEffect(Unit) {
        Snack.events.collect { e ->
            val result = snackbar.showSnackbar(
                message = e.message,
                actionLabel = e.action,
                duration = if (e.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) e.onAction?.invoke()
        }
    }

    // Signed out (by the user, account deletion, or an expired session): back to sign in.
    LaunchedEffect(session == null, inMain) {
        if (session == null && inMain) nav.reset(Routes.AUTH)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, modifier = if (showTabs) Modifier else Modifier.navigationBarsPadding().imePadding()) },
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                if (route != tab.route) {
                                    nav.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.LAUNCH,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            composable(Routes.LAUNCH) {
                LaunchScreen(onDestination = { nav.reset(it) })
            }
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onDone = { nav.reset(Routes.AUTH) })
            }
            navigation(startDestination = Routes.MOBILE, route = Routes.AUTH) {
                composable(Routes.MOBILE) {
                    MobileNumberScreen(onOtpSent = { mobile -> nav.navigate(Routes.otp(mobile)) })
                }
                composable(Routes.OTP, arguments = listOf(navArgument("mobile") { type = NavType.StringType })) { e ->
                    val mobile = e.arguments?.getString("mobile").orEmpty()
                    OtpScreen(
                        mobile = mobile,
                        onVerified = { needsSetup -> nav.reset(if (needsSetup) Routes.SETUP else Routes.MAIN) },
                        onEditNumber = { nav.popBackStack() },
                    )
                }
            }
            composable(Routes.SETUP) {
                ProfileFormScreen(isSetup = true, onDone = { nav.reset(Routes.MAIN) }, onBack = {})
            }
            navigation(startDestination = Routes.HOME, route = Routes.MAIN) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onNewVisit = { nav.navigate(Routes.newVisit()) },
                        onOpenVisit = { nav.navigate(Routes.visit(it)) },
                    )
                }
                composable(Routes.PATIENTS) {
                    PatientsScreen(
                        onOpenPatient = { nav.navigate(Routes.patient(it)) },
                        onNewVisit = { nav.navigate(Routes.newVisit()) },
                    )
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(onEditProfile = { nav.navigate(Routes.EDIT_PROFILE) })
                }
                composable(Routes.EDIT_PROFILE) {
                    ProfileFormScreen(isSetup = false, onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() })
                }
                composable(
                    Routes.NEW_VISIT,
                    arguments = listOf(navArgument("patientId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { e ->
                    NewVisitScreen(
                        presetPatientId = e.arguments?.getString("patientId"),
                        onClose = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                        onViewVisit = { nav.navigate(Routes.visit(it)) },
                    )
                }
                composable(Routes.VISIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    VisitDetailsScreen(
                        visitId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onCollect = { nav.navigate(Routes.pay(it)) },
                        onOpenPatient = { nav.navigate(Routes.patient(it)) },
                    )
                }
                composable(Routes.PAY, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    CollectPaymentScreen(
                        visitId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onDone = { nav.popBackStack() },
                        onAddUpi = { nav.navigate(Routes.EDIT_PROFILE) },
                    )
                }
                composable(Routes.PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    PatientRecordScreen(
                        patientId = e.arguments?.getString("id").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onOpenVisit = { nav.navigate(Routes.visit(it)) },
                        onNewVisit = { nav.navigate(Routes.newVisit(it)) },
                        onEdit = { nav.navigate(Routes.editPatient(it)) },
                        onCollect = { nav.navigate(Routes.pay(it)) },
                    )
                }
                composable(Routes.EDIT_PATIENT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    EditPatientScreen(patientId = e.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
                }
            }
        }
    }
}
