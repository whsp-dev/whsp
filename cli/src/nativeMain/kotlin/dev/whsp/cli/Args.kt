package dev.whsp.cli

import dev.whsp.core.WhspCrypto

/** The command line can't be run as written: the CLI prints [message] and exits with [ExitCode.USAGE]. */
class UsageException(message: String) : Exception(message)

/** One command's arguments, split into options (`--name value`, `--name=value`, repeatable), flags and positionals. */
class Args(private val values: Map<String, List<String>>, private val flags: Set<String>, val positionals: List<String>) {
    /** The option's value, or null when it wasn't given; refuses one given twice. */
    fun single(name: String): String? {
        val all = values[name].orEmpty()
        if (all.size > 1) throw UsageException("--$name is given more than once")
        return all.firstOrNull()
    }

    /** Every value of a repeatable option, in order. */
    fun all(name: String): List<String> = values[name].orEmpty()

    fun has(flag: String): Boolean = flag in flags

    companion object {
        /**
         * Parses [args] against the options that take a value and the flags that don't. Everything after `--`, and `-` on its own,
         * is a positional, so a message may start with a dash. So is a topic id that starts with one (ids are base64url, so about
         * one in 64 does), unless it's also the name of an option or flag.
         */
        fun parse(args: List<String>, options: Set<String>, flags: Set<String>): Args {
            val values = LinkedHashMap<String, MutableList<String>>()
            val given = HashSet<String>()
            val positionals = ArrayList<String>()
            var i = 0
            while (i < args.size) {
                val arg = args[i++]
                when {
                    arg == "--" -> {
                        positionals += args.subList(i, args.size)
                        i = args.size
                    }
                    arg.startsWith("-") && WhspCrypto.isValidTopicId(arg) && arg.trimStart('-').let { it !in options && it !in flags } ->
                        positionals += arg
                    arg.startsWith("--") -> {
                        val name = arg.removePrefix("--").substringBefore('=')
                        val inline = if ('=' in arg) arg.substringAfter('=') else null
                        when (name) {
                            in flags -> {
                                if (inline != null) throw UsageException("--$name takes no value")
                                given += name
                            }
                            in options -> {
                                val value = inline ?: args.getOrNull(i++) ?: throw UsageException("--$name needs a value")
                                values.getOrPut(name) { ArrayList() } += value
                            }
                            else -> throw UsageException("unknown option --$name")
                        }
                    }
                    arg.length > 1 && arg.startsWith("-") -> throw UsageException("unknown option $arg")
                    else -> positionals += arg
                }
            }
            return Args(values, given, positionals)
        }
    }
}
