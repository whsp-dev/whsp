package dev.whsp.client

import dev.whsp.core.ClientPlatform
import dev.whsp.core.WhspClient

/** What the client's tests name themselves on the wire: a current CLI. */
val TEST_CLIENT = WhspClient(ClientPlatform.CLI, "1.3.0")
