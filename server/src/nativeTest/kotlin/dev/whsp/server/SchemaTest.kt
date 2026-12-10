package dev.whsp.server

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The schema as SQLite holds it, one line per table, column, foreign key and index, from its own catalogue: what a database made by
 * the .sq files has, however they're written.
 */
fun WhspDatabase.schema(): String = buildString {
    val tables = query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
    for (table in tables.map { it.single().orEmpty() }) {
        appendLine("table $table")
        // AUTOINCREMENT (ids never reused) shows only in the table's own SQL.
        val sql = query("SELECT sql FROM sqlite_master WHERE name = ?", table).single().single().orEmpty()
        query("""SELECT name, type, "notnull", pk, dflt_value FROM pragma_table_info(?) ORDER BY cid""", table, columns = 5)
            .forEach { column ->
                val key = column[3] != "0"
                val flags = listOfNotNull(
                    "NOT NULL".takeIf { column[2] == "1" },
                    "PRIMARY KEY".takeIf { key },
                    "AUTOINCREMENT".takeIf { key && "AUTOINCREMENT" in sql.uppercase() },
                    column[4]?.let { "DEFAULT $it" },
                )
                appendLine("  ${column[0]} ${(listOf(column[1]) + flags).joinToString(" ")}")
            }
        query("""SELECT "from", "table", "to", on_delete FROM pragma_foreign_key_list(?) ORDER BY id, seq""", table, columns = 4)
            .forEach { key -> appendLine("  foreign key ${key[0]} -> ${key[1]}(${key[2]}) on delete ${key[3]}") }
        // UNIQUE constraints, then the schema's own indexes. SQLite names a constraint's index itself; a primary key's is left out, as
        // its column already says it.
        val indexes = """SELECT name, "unique", origin FROM pragma_index_list(?) WHERE origin != 'pk' ORDER BY origin DESC, name"""
        query(indexes, table, columns = 3).forEach { (index, unique, origin) ->
            val indexed = query("SELECT name FROM pragma_index_info(?) ORDER BY seqno", index.orEmpty()).joinToString(", ") { it.single().orEmpty() }
            val label = if (origin == "u") "unique" else "index $index" + if (unique == "1") " unique" else ""
            appendLine("  $label ($indexed)")
        }
    }
}

// Version 10 (1.sqm added delta sync, 2.sqm history pages, 3.sqm devices, 4.sqm browsers' keys and the server's key, 5.sqm the daily
// message count, 6.sqm an iPhone's APNs environment, 7.sqm sealed device names, 8.sqm webhook topics, 9.sqm subscriptions, payments and hourly message counts). A change to the schema is a conscious one: it fails here until this pin changes with it, and it ships with the
// next numbered migration (server/src/commonMain/sqldelight/migrations/<n>.sqm takes version n to n + 1), which MigrationTest
// checks.
private val PINNED = """
table account
  id TEXT NOT NULL PRIMARY KEY
  email TEXT NOT NULL
  auth_salt BLOB NOT NULL
  auth_hash BLOB NOT NULL
  recovery_salt BLOB NOT NULL
  recovery_hash BLOB NOT NULL
  created_at_ms INTEGER NOT NULL
  sync_seq INTEGER NOT NULL DEFAULT 0
  pruned_seq INTEGER NOT NULL DEFAULT 0
  publish_day INTEGER NOT NULL DEFAULT 0
  publish_count INTEGER NOT NULL DEFAULT 0
  unique (email)
table device
  account_id TEXT NOT NULL PRIMARY KEY
  id TEXT NOT NULL PRIMARY KEY
  session_token_hash BLOB NOT NULL
  platform TEXT NOT NULL
  push_token TEXT NOT NULL
  created_at_ms INTEGER NOT NULL
  registered_at_ms INTEGER NOT NULL
  web_p256dh TEXT
  web_auth TEXT
  apns_environment TEXT
  sealed_name TEXT
  foreign key session_token_hash -> session(token_hash) on delete CASCADE
  foreign key account_id -> account(id) on delete CASCADE
  unique (push_token)
  index device_registered (registered_at_ms)
  index device_session (session_token_hash)
table device_muted_topic
  account_id TEXT NOT NULL PRIMARY KEY
  device_id TEXT NOT NULL PRIMARY KEY
  topic_id TEXT NOT NULL PRIMARY KEY
  foreign key account_id -> device(account_id) on delete CASCADE
  foreign key device_id -> device(id) on delete CASCADE
table device_pairing
  id TEXT NOT NULL PRIMARY KEY
  user_code TEXT NOT NULL
  cli_public_key TEXT NOT NULL
  device_name TEXT NOT NULL
  status TEXT NOT NULL
  account_id TEXT
  session_token_hash BLOB
  sealed_bundle TEXT
  created_at_ms INTEGER NOT NULL
  expires_at_ms INTEGER NOT NULL
  foreign key account_id -> account(id) on delete CASCADE
  unique (user_code)
  index device_pairing_expiry (expires_at_ms)
table invoice_intent
  payment_intent_id TEXT NOT NULL PRIMARY KEY
  invoice_id TEXT NOT NULL
table message
  seq INTEGER PRIMARY KEY AUTOINCREMENT
  id TEXT NOT NULL
  topic_id TEXT NOT NULL
  version INTEGER NOT NULL
  ciphertext TEXT NOT NULL
  priority INTEGER NOT NULL
  created_at_ms INTEGER NOT NULL
  expires_at_ms INTEGER NOT NULL
  account_id TEXT NOT NULL DEFAULT ''
  account_seq INTEGER NOT NULL DEFAULT 0
  foreign key topic_id -> topic(id) on delete CASCADE
  unique (id)
  index message_account (account_id, account_seq)
  index message_expiry (expires_at_ms)
  index message_topic (topic_id, seq)
  index message_topic_account (topic_id, account_seq)
table payment
  id TEXT NOT NULL PRIMARY KEY
  account_id TEXT
  kind TEXT NOT NULL
  customer_id TEXT
  subscription_id TEXT
  payment_intent_id TEXT
  interval TEXT
  amount_cents INTEGER
  currency TEXT
  paid_at_ms INTEGER NOT NULL
  period_end_ms INTEGER
  refund_charge_id TEXT
  refunded_at_ms INTEGER
  account_deleted INTEGER NOT NULL DEFAULT 0
  foreign key account_id -> account(id) on delete SET NULL
  unique (refund_charge_id)
  index payment_account (account_id, paid_at_ms)
  index payment_intent (payment_intent_id)
  index payment_subscription (subscription_id)
table publish_hour
  account_id TEXT NOT NULL PRIMARY KEY
  hour INTEGER NOT NULL PRIMARY KEY
  count INTEGER NOT NULL
  foreign key account_id -> account(id) on delete CASCADE
  index publish_hour_hour (hour)
table server_key
  name TEXT NOT NULL PRIMARY KEY
  private_key BLOB NOT NULL
  public_key BLOB NOT NULL
  created_at_ms INTEGER NOT NULL
table session
  token_hash BLOB NOT NULL PRIMARY KEY
  account_id TEXT NOT NULL
  device_name TEXT NOT NULL
  created_at_ms INTEGER NOT NULL
  last_used_at_ms INTEGER NOT NULL
  foreign key account_id -> account(id) on delete CASCADE
  index session_account (account_id)
table subscription
  id TEXT NOT NULL PRIMARY KEY
  account_id TEXT
  customer_id TEXT
  status TEXT
  cancelling INTEGER NOT NULL DEFAULT 0
  ended_at_ms INTEGER
  updated_at_ms INTEGER NOT NULL
  account_deleted INTEGER NOT NULL DEFAULT 0
  foreign key account_id -> account(id) on delete SET NULL
  index subscription_account (account_id)
table tombstone
  account_id TEXT NOT NULL PRIMARY KEY
  seq INTEGER NOT NULL PRIMARY KEY
  topic_id TEXT NOT NULL
  message_id TEXT
  removed_at_ms INTEGER NOT NULL
  foreign key account_id -> account(id) on delete CASCADE
  index tombstone_removed (removed_at_ms)
table topic
  id TEXT NOT NULL PRIMARY KEY
  account_id TEXT NOT NULL
  created_at_ms INTEGER NOT NULL
  kind TEXT NOT NULL DEFAULT 'sealed'
  public_key TEXT
  webhook_token_hash BLOB
  foreign key account_id -> account(id) on delete CASCADE
  index topic_account (account_id)
  index topic_webhook_token unique (webhook_token_hash)
table vault
  account_id TEXT NOT NULL PRIMARY KEY
  revision INTEGER NOT NULL
  encrypted_vault TEXT NOT NULL
  password_wrapped_key TEXT NOT NULL
  recovery_wrapped_key TEXT NOT NULL
  updated_at_ms INTEGER NOT NULL
  foreign key account_id -> account(id) on delete CASCADE
""".trimStart()

class SchemaTest {
    @Test
    fun `the schema is the pinned one line for line`() {
        val database = WhspDatabase.inMemory()
        try {
            assertEquals(PINNED, database.schema())
        } finally {
            database.close()
        }
    }
}
