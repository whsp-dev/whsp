package dev.whsp.ui.settings

import dev.whsp.client.ErrorCode
import dev.whsp.client.ServerRefusal
import dev.whsp.client.ServerUrl
import dev.whsp.client.Unreachable
import dev.whsp.core.AccountPlan
import dev.whsp.core.AccountStatus
import dev.whsp.data.AppConfig
import dev.whsp.data.AppSettings
import dev.whsp.data.Device
import dev.whsp.data.DeviceList
import dev.whsp.data.FakeDevices
import dev.whsp.data.FakePlan
import dev.whsp.data.FakeSession
import dev.whsp.data.MemoryPreferences
import dev.whsp.data.PlanStatus
import dev.whsp.data.SessionState
import dev.whsp.data.WakeUps
import dev.whsp.ui.MainDispatcherRule
import dev.whsp.ui.changes.WhatsNew
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.error_unreachable
import dev.whsp.ui.theme.ThemeChoice
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class SettingsViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val session = FakeSession(FakeSession.unlocked("alice@example.com"))
    private val preferences = MemoryPreferences()
    private val config = AppConfig(ServerUrl.parse("https://whsp.example.com"), "0.1.0", "abc123")

    private val devices = FakeDevices(DeviceList(listOf(phone("me", mine = true), phone("old")), max = 2))
    private val wakeUps = WakeUps()

    // A server that sells Pro, as whsp.dev: a Free plan shows there.
    private val plan = FakePlan(status(AccountPlan.FREE))

    private var nowMs = NOW_MS
    private val clock = object : Clock {
        override fun now() = Instant.fromEpochMilliseconds(nowMs)
    }

    private fun viewModel() = SettingsViewModel(session, AppSettings(preferences), config, WhatsNew(preferences, emptyList()), devices, wakeUps, plan, clock)

    @Test
    fun `settings show the account the server and the version`() {
        val state = viewModel().uiState.value
        assertEquals("alice@example.com", state.email)
        assertEquals("whsp.example.com", state.server)
        assertEquals("0.1.0", state.version)
        assertEquals(ThemeChoice.System, state.theme)
    }

    @Test
    fun `a theme picked shows at once and is kept on the phone`() {
        val model = viewModel()
        model.onTheme(ThemeChoice.Dark)
        assertEquals(ThemeChoice.Dark, model.uiState.value.theme)
        assertEquals(ThemeChoice.Dark, preferences.theme)
        assertEquals(ThemeChoice.Dark, AppSettings(preferences).theme.value)
    }

    @Test
    fun `lock locks the session`() {
        viewModel().onLock()
        assertEquals(1, session.locks)
        assertEquals(SessionState.Locked("alice@example.com"), session.state.value)
    }

    @Test
    fun `sign out signs the session out`() {
        viewModel().onSignOut()
        assertEquals(1, session.signOuts)
    }

    @Test
    fun `the devices row counts the account's devices against the server's limit`() {
        val state = viewModel().uiState.value
        assertEquals(2, state.devices?.devices?.size)
        assertEquals(2, state.devices?.max)
        assertFalse(state.noRoom)
    }

    @Test
    fun `with no room replacing a device frees its place and registers this one again`() {
        val model = viewModel()
        wakeUps.refused(ServerRefusal(403, ErrorCode.DEVICE_LIMIT, "too many devices", limit = 2))
        assertTrue(model.uiState.value.noRoom)
        model.onReplace("old")
        assertEquals(listOf("old"), devices.replaced)
        assertEquals(null, model.uiState.value.replacing)
        assertEquals(listOf("me"), model.uiState.value.devices?.devices?.map { it.id })
    }

    @Test
    fun `the plan shows its limits and what the account uses of them`() {
        val shown = viewModel().uiState.value.plan
        assertEquals(PlanItem(pro = false, topicCount = 3, maxTopicCount = 5, todayMessageCount = 12, maxDailyMessageCount = 250), shown)
    }

    @Test
    fun `a pro plan shows when its period ends and whether it renews`() {
        plan.status = status(AccountPlan.PRO, endsAtMs = NOW_MS + DAY_MS, renews = true)
        val shown = checkNotNull(viewModel().uiState.value.plan)
        assertTrue(shown.pro)
        assertEquals(NOW_MS + DAY_MS, shown.endsAtMs)
        assertTrue(shown.renews)
    }

    @Test
    fun `a pro plan the server gives says so and shows no date`() {
        plan.status = status(AccountPlan.PRO, endsAtMs = NOW_MS + DAY_MS, renews = true, granted = true)
        val shown = checkNotNull(viewModel().uiState.value.plan)
        assertTrue(shown.pro && shown.granted)
        assertNull(shown.endsAtMs)
    }

    @Test
    fun `a pro period already over shows no date while its renewal is still due`() {
        plan.status = status(AccountPlan.PRO, endsAtMs = NOW_MS - DAY_MS, renews = true)
        val shown = checkNotNull(viewModel().uiState.value.plan)
        assertTrue(shown.pro)
        assertNull(shown.endsAtMs)
    }

    @Test
    fun `the plan is read again when settings come back to the front`() {
        val model = viewModel()
        model.onShown()
        assertFalse(checkNotNull(model.uiState.value.plan).pro)
        plan.status = status(AccountPlan.PRO, endsAtMs = NOW_MS + DAY_MS, renews = true)
        model.onShown()
        assertTrue(checkNotNull(model.uiState.value.plan).pro)
    }

    @Test
    fun `a free plan on a server that sells nothing leaves the section out`() {
        plan.sells = false
        assertNull(viewModel().uiState.value.plan)
    }

    @Test
    fun `a pro plan on a server that sells nothing still shows`() {
        plan.sells = false
        plan.status = status(AccountPlan.PRO, endsAtMs = NOW_MS + DAY_MS)
        assertTrue(checkNotNull(viewModel().uiState.value.plan).pro)
    }

    @Test
    fun `a free plan shows no end even when a pro period once ended`() {
        plan.status = status(AccountPlan.FREE, endsAtMs = 1_700_000_000_000L)
        assertNull(viewModel().uiState.value.plan?.endsAtMs)
    }

    @Test
    fun `a plan already read shows as settings open even when it can't be read again`() {
        plan.held.value = PlanStatus(status(AccountPlan.PRO, endsAtMs = NOW_MS + DAY_MS), sells = true)
        plan.fails = Unreachable("whsp.example.com", "offline")
        assertTrue(checkNotNull(viewModel().uiState.value.plan).pro)
    }

    @Test
    fun `a plan that can't be read leaves its section out`() {
        plan.fails = Unreachable("whsp.example.com", "offline")
        val state = viewModel().uiState.value
        assertNull(state.plan)
        assertEquals("alice@example.com", state.email)
    }

    @Test
    fun `a replace that fails says why and frees nothing`() {
        val model = viewModel()
        devices.fails = Unreachable("whsp.example.com", "offline")
        model.onReplace("old")
        assertEquals(UiMessage(Res.string.error_unreachable), model.uiState.value.replaceError)
        assertEquals(emptyList(), devices.replaced)
    }
}

private const val NOW_MS = 1_796_472_000_000L
private const val DAY_MS = 86_400_000L

private fun phone(id: String, mine: Boolean = false) =
    Device(id, browser = false, name = id, createdAtMs = 0, registeredAtMs = 0, expiresAtMs = 0, thisDevice = mine)

private fun status(plan: String, endsAtMs: Long? = null, renews: Boolean = false, granted: Boolean = false) = AccountStatus(
    accountId = "a1",
    email = "alice@example.com",
    createdAtMs = 0,
    plan = plan,
    planEndsAtMs = endsAtMs,
    renews = renews,
    planGranted = granted,
    maxTopicCount = 5,
    maxDailyMessageCount = 250,
    maxTtlSeconds = 86_400,
    topicCount = 3,
    todayMessageCount = 12,
)
