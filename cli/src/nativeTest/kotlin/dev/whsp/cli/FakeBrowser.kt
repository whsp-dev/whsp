package dev.whsp.cli

import io.ktor.client.HttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

/** A browser that hands the page `whsp login` opens to the test. */
internal class FakeBrowser : Browser {
    val opened = CompletableDeferred<String>()

    override fun open(url: String) {
        opened.complete(url)
    }
}

/** The environment that keeps a test's session in [dir]. */
internal fun configEnv(dir: String) = mapOf("XDG_CONFIG_HOME" to dir)

/** Runs `whsp login` and approves it from [web]; the CLI's run. */
internal suspend fun login(http: HttpClient, server: String, dir: String, web: WebAccount, vararg extra: String): CliRun = coroutineScope {
    val browser = FakeBrowser()
    val run = async {
        runCli(http, "login", "--server", server, *extra, env = configEnv(dir), browser = browser, sleep = { delay(10) })
    }
    web.approve(withTimeout(10_000) { browser.opened.await() })
    withTimeout(10_000) { run.await() }
}
