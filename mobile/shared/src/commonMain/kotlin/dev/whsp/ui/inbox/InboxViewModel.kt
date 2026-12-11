package dev.whsp.ui.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.whsp.client.ErrorCode
import dev.whsp.core.RelayMessage
import dev.whsp.core.VaultTopic
import dev.whsp.data.CachedMessage
import dev.whsp.data.InboxEvent
import dev.whsp.data.InboxSource
import dev.whsp.data.LiveStatus
import dev.whsp.data.OpenedMessage
import dev.whsp.data.PAGE_SIZE
import dev.whsp.data.Session
import dev.whsp.data.SessionState
import dev.whsp.data.Topics
import dev.whsp.data.WakeUps
import dev.whsp.data.matchesSearch
import dev.whsp.data.openMessage
import dev.whsp.data.searchTerms
import dev.whsp.ui.common.Doing
import dev.whsp.ui.common.UiMessage
import dev.whsp.ui.common.errorMessage
import dev.whsp.ui.components.feedback.LiveState
import dev.whsp.ui.message.MessageHandoff
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * The inbox (docs/MOBILE.md, A4): every unmuted topic's messages, or the picked topic's, muted or not, newest first, a page at a time (decision 10). The newest page
 * opens first and older ones as the reader scrolls near the end; messages far off screen let their plaintext go and are opened
 * again from the cache when the reader comes back. A live message is opened alone, never the rest of the list. The search runs
 * here over opened messages, then on through older pages a page at a time until it's done, stopped, or has found [SEARCH_MATCHES],
 * keeping only its matches.
 *
 * Nothing shows half-made: a new filter's rows replace the old ones once the first of them are open, and a live message joins once
 * it's open. Only when that takes longer than [OPENING_DELAY] does the list say it's opening, so a quick change never flickers.
 *
 * Messages are opened on [opening], off the main thread; everything else runs on it, so the state needs no locks.
 */
@OptIn(FlowPreview::class)
class InboxViewModel(
    private val source: InboxSource,
    private val session: Session,
    private val topicStore: Topics,
    private val opening: CoroutineDispatcher = Dispatchers.Default,
    private val wakeUps: WakeUps = WakeUps(),
    private val handoff: MessageHandoff = MessageHandoff(),
    private val searchMatches: Int = SEARCH_MATCHES,
) : ViewModel() {
    private val mutableState = MutableStateFlow(InboxUiState())
    val uiState: StateFlow<InboxUiState> = mutableState.asStateFlow()

    private var vault: List<VaultTopic> = vaultOf(session.state.value)

    /** The filter the rows show, and the one picked: they differ while the picked one's rows are opening. */
    private var filter = InboxFilter()
    private var chosen = InboxFilter()

    /** The list for the server's filters, newest first, as far down as it's been loaded. */
    private var entries: List<CachedMessage> = emptyList()
    private val opened = mutableMapOf<String, OpenedMessage>()
    private val unreadable = mutableSetOf<String>()
    private val deleting = mutableSetOf<String>()

    /** Live messages being opened, kept out of the list until they are (or until [OPENING_DELAY] has passed). */
    private val arriving = mutableSetOf<String>()
    private var more = false
    private var ready = false
    private var loadingOlder = false
    private var olderError: UiMessage? = null
    private var deleteError: UiMessage? = null
    private var unmuting = false
    private var unmuteError: UiMessage? = null
    private var live = LiveState.Waiting
    private var connectedOnce = false

    /** Counts down [LIVE_GRACE] while the connection is down, before the dot says so. */
    private var grace: Job? = null
    private var window = 0..PAGE_SIZE
    private var loads: Job? = null
    private var openJob: Job? = null

    /** The rows for [chosen] being made ready: a first page fetched (if [fetching]) and its first rows opened. */
    private var switching: Job? = null
    private var fetching = false

    /** Events while [switching], applied again to the new list in case its page was read before they happened. */
    private val missed = mutableListOf<InboxEvent>()

    /** Whether making the list ready has taken long enough to say so ([OPENING_DELAY]). */
    private var slow = false
    private var waiting: Job? = null

    /** How many times the rows were replaced by a new list ([InboxUiState.list]). */
    private var lists = 0

    private val query = MutableStateFlow("")
    private var terms: List<String> = emptyList()
    private var matches: List<OpenedMessage> = emptyList()
    private val searched = mutableSetOf<String>()

    /** The search's state, null without one; how far it has looked is counted from the list as it is ([progress]). */
    private var search: SearchState? = null

    /** How many matches there may be before the search pauses. */
    private var pauseAt = searchMatches
    private var fullHidden = false
    private var searchJob: Job? = null

    /** The vault's topics the server no longer carries ([Topics.gone]). */
    private var gone: Set<String> = emptySet()

    init {
        viewModelScope.launch { source.ready.collect { if (it) reload() } }
        viewModelScope.launch { source.events.collect(::onEvent) }
        viewModelScope.launch { source.status.collect(::onStatus) }
        viewModelScope.launch { session.state.map(::vaultOf).distinctUntilChanged().collect(::onVault) }
        viewModelScope.launch {
            topicStore.gone.collect {
                gone = it
                publish()
            }
        }
        // Shown with the topics not yet listed since this account opened (the listing as it unlocked failed): listed now.
        topicStore.checkTopics(always = false)
        viewModelScope.launch {
            wakeUps.refusal.collect { refusal ->
                // A new refusal shows the card again after Not now; a registration that went through hides it for good.
                if (refusal == null) fullHidden = false
                val full = refusal?.takeIf { it.code == ErrorCode.DEVICE_LIMIT && !fullHidden }?.let { DevicesFull(it.limit) }
                mutableState.value = mutableState.value.copy(devicesFull = full)
            }
        }
        viewModelScope.launch {
            // The search starts once typing rests; a blank one ends it at once.
            query.debounce { if (it.isBlank()) 0.milliseconds else SEARCH_DELAY }.distinctUntilChanged().collect(::onSearch)
        }
        waitForList()
        publish()
    }

    fun onQuery(text: String) {
        query.value = text
        mutableState.value = mutableState.value.copy(query = text)
    }

    /** Shows what [next] picks: a topic (or every unmuted one), high and up, unread. */
    fun onFilter(next: InboxFilter) = setFilter(next)

    /** The rows from [first] to [last] are on screen: open what's near them, let go of what's far, and load more near the end. */
    fun onVisible(first: Int, last: Int) {
        if (window == first..last) return
        window = first..last
        openNearby()
        if (search == null && last >= visible().size - LOAD_AHEAD) loadOlder()
    }

    /** Loads the next older page, or retries the one that failed. */
    fun onLoadOlder() {
        olderError = null
        if (ready) loadOlder() else reload()
    }

    fun onDelete(id: String) {
        val message = find(id) ?: return
        deleting += id
        deleteError = null
        publish()
        viewModelScope.launch {
            try {
                source.delete(message.topicId, id)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // Refused or unreachable: the message comes back, and the reason shows above the list.
                deleteError = errorMessage(e, Doing.Delete)
            } finally {
                deleting -= id
                publish()
            }
        }
    }

    /** Not now on the card that says every place is taken: hidden until the server refuses this device again. */
    fun onHideDevicesFull() {
        fullHidden = true
        mutableState.value = mutableState.value.copy(devicesFull = null)
    }

    /** Unmutes the picked topic: it stays picked, its note goes and its chip moves up among the others. */
    fun onUnmute() {
        val topic = chosen.topic ?: return
        unmuting = true
        unmuteError = null
        publish()
        viewModelScope.launch {
            try {
                topicStore.setMuted(topic, false)
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                // Refused or unreachable: the topic stays muted, and the reason shows under the note.
                unmuteError = errorMessage(e, Doing.Vault)
            } finally {
                unmuting = false
                publish()
            }
        }
    }

    /** Hands the message about to open to its screen, so it shows at once ([MessageHandoff]). */
    fun onOpen(id: String) {
        find(id)?.let(handoff::give)
    }

    private fun find(id: String): OpenedMessage? = opened[id] ?: matches.firstOrNull { it.id == id }

    fun onMarkRead(id: String) {
        viewModelScope.launch { source.markRead(listOf(id)) }
    }

    fun onStopSearch() {
        if (search != SearchState.Running) return
        searchJob?.cancel()
        search = SearchState.Stopped
        publish()
    }

    /** Carries a stopped or paused search on through older pages, for as many matches again. A list that failed to load is loaded first, and searched once it has. */
    fun onResumeSearch() {
        if (search != SearchState.Stopped && search != SearchState.Paused) return
        pauseAt = matches.size + searchMatches
        if (ready) runSearch() else reload()
    }

    private fun setFilter(next: InboxFilter) {
        if (next == chosen) return
        if (next.topic != chosen.topic) unmuteError = null
        chosen = next
        // Unread only is this phone's own: the loaded list has what it needs. The server's filters need a page of their own.
        switchList(fetch = !ready || next.cache != filter.cache)
    }

    private fun reload() = switchList(fetch = true)

    /**
     * Makes the list for [chosen] ready while the current rows stay on screen: fetches its first page if [fetch], opens the rows
     * that will be in view, then shows them all at once.
     */
    private fun switchList(fetch: Boolean) {
        switching?.cancel()
        missed.clear()
        if (fetch) {
            // A page still coming for the old filter would land in the new list.
            loads?.cancel()
            loadingOlder = false
            fetching = true
        }
        if (search != null) {
            searchJob?.cancel()
            search = SearchState.Running
        }
        waitForList()
        publish()
        val next = chosen
        switching = viewModelScope.launch {
            val page =
                try {
                    if (fetch) source.page(next.cache, null) else null
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    // Offline with nothing cached, or refused: say so where the list would be, with a way to try again.
                    filter = next
                    ready = false
                    olderError = errorMessage(e, Doing.Load)
                    settle()
                    return@launch
                }
            val shown = visible(page?.messages ?: entries, next)
            val near = shown.slice(nearby(window, NEAR, shown.size)).filter { it.message.id !in opened }
            val keys = vaultKeys()
            val results = withContext(opening) { near.map { it to openMessage(it, keys) } }
            filter = next
            if (page != null) {
                entries = page.messages
                more = page.more
                ready = true
                olderError = null
                opened.keys.retainAll(entries.map { it.message.id }.toSet())
            }
            keep(results, keys)
            settle()
        }
    }

    /** The new list is ready, or failed: show it, with what happened while it was being made, and search it if a search is on. */
    private fun settle() {
        switching = null
        lists++
        fetching = false
        waiting?.cancel()
        slow = false
        val replay = missed.toList()
        missed.clear()
        replay.forEach(::onEvent)
        afterChange()
        // A search looks through the new list from the top, unless it was stopped meanwhile or there's no list to look through.
        if (search != null) {
            forgetMatches()
            if (search == SearchState.Running) runSearch() else publish()
        }
    }

    /** Says the list is opening once [OPENING_DELAY] has passed without it being ready. */
    private fun waitForList() {
        if (slow || waiting?.isActive == true) return
        waiting = viewModelScope.launch {
            delay(OPENING_DELAY)
            slow = true
            publish()
        }
    }

    /** Whether the next page can be asked for: the first is in, there's more, and nothing's loading or waiting for a retry. */
    private val canLoadOlder: Boolean get() = ready && !fetching && more && !loadingOlder && olderError == null

    private fun loadOlder() {
        if (!canLoadOlder) return
        loadingOlder = true
        publish()
        loads = viewModelScope.launch { fetchOlder() }
    }

    /** Fetches the page below the last loaded message; true if it got one. */
    private suspend fun fetchOlder(): Boolean {
        val before = entries.lastOrNull()?.message?.seq
        return try {
            val page = source.page(filter.cache, before)
            val known = entries.map { it.message.id }.toSet()
            entries = entries + page.messages.filter { it.message.id !in known }
            more = page.more
            olderError = null
            true
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            // The button at the end of the list says why, and tries again.
            olderError = errorMessage(e, Doing.Load)
            false
        } finally {
            loadingOlder = false
            afterChange()
        }
    }

    private fun onEvent(event: InboxEvent) {
        if (switching != null && event != InboxEvent.Reset) missed += event
        when (event) {
            is InboxEvent.Added -> added(event.messages)
            is InboxEvent.Removed -> removed { it.isGone(event) }
            is InboxEvent.Read -> read(event.ids)
            InboxEvent.Reset -> reload()
        }
    }

    private fun added(messages: List<RelayMessage>) {
        if (!ready) return
        val known = entries.map { it.message.id }.toSet()
        val fresh = messages.filter { filter.cache.matches(it) && it.id !in known }.map { CachedMessage(it, read = false) }
        if (fresh.isEmpty()) return
        entries = (fresh + entries).sortedByDescending { it.message.seq ?: Long.MAX_VALUE }
        // A live message is opened on its own, and searched if a search is on. It joins the list once it's open, or, if that's
        // slow, as a placeholder after the delay.
        val ids = fresh.map { it.message.id }.toSet()
        arriving += ids
        viewModelScope.launch {
            val keys = vaultKeys()
            val placeholder = launch {
                delay(OPENING_DELAY)
                arriving -= ids
                afterChange()
            }
            val results = withContext(opening) { fresh.map { it to openMessage(it, keys) } }
            placeholder.cancel()
            arriving -= ids
            keep(results, keys)
            if (search != null) {
                searched += results.mapNotNull { it.second?.id }
                found(results.mapNotNull { it.second })
            }
            afterChange()
        }
    }

    /**
     * Keeps what opened, and leaves out for good what won't with its topic's key in [keys]. One of a topic [keys] didn't have yet
     * (made elsewhere, its message ahead of the vault that names it) waits out of the list and opens once the vault has it.
     */
    private fun keep(results: List<Pair<CachedMessage, OpenedMessage?>>, keys: Map<String, VaultTopic>) = results.forEach { (entry, message) ->
        when {
            message != null -> opened[message.id] = message
            entry.message.topicId in keys -> unreadable += entry.message.id
        }
    }

    private fun removed(gone: (RelayMessage) -> Boolean) {
        entries = entries.filterNot { gone(it.message) }
        matches = matches.filterNot { gone(it.relay) }
        opened.values.removeAll { gone(it.relay) }
        afterChange()
    }

    private fun read(ids: Set<String>) {
        entries = entries.map { if (it.message.id in ids) it.copy(read = true) else it }
        matches = matches.map { if (it.id in ids) it.copy(read = true) else it }
        ids.forEach { id -> opened[id]?.let { opened[id] = it.copy(read = true) } }
        afterChange()
    }

    // Down only counts once it has lasted [LIVE_GRACE]: a quick (re)connect goes from a still dot to live without a warning. A pause
    // (the app in the background) isn't a drop, so coming back connects afresh rather than reconnecting.
    private fun onStatus(status: LiveStatus) {
        when (status) {
            LiveStatus.Live, LiveStatus.Paused -> {
                connectedOnce = status == LiveStatus.Live
                grace?.cancel()
                grace = null
                live = if (status == LiveStatus.Live) LiveState.Live else LiveState.Waiting
            }
            LiveStatus.Offline, LiveStatus.Connecting -> if (live == LiveState.Live || (live == LiveState.Waiting && grace == null)) {
                live = LiveState.Waiting
                grace = viewModelScope.launch {
                    delay(LIVE_GRACE)
                    grace = null
                    live = if (connectedOnce) LiveState.Reconnecting else LiveState.Connecting
                    publish()
                }
            }
        }
        publish()
    }

    private fun onVault(topics: List<VaultTopic>) {
        val before = followed()
        vault = topics
        val now = followed()
        // A filter on a topic since removed shows everything again. A muted one stays picked: muting leaves it out of All only.
        val topic = chosen.topic
        if (topic != null && topics.none { it.topicId == topic }) {
            setFilter(chosen.copy(topic = null))
            return
        }
        matches = matches.filter { it.topicId in now }
        // A topic the list didn't show (unmuted, or new here) has messages the search hasn't looked at.
        if (search != null && ready && !before.containsAll(now)) startSearch()
        afterChange()
    }

    private fun onSearch(text: String) {
        val next = searchTerms(text)
        if (next == terms) return
        terms = next
        if (terms.isNotEmpty()) {
            startSearch()
            return
        }
        searchJob?.cancel()
        forgetMatches()
        search = null
        afterChange()
    }

    /** Looks through the list from the top, afresh. */
    private fun startSearch() {
        forgetMatches()
        runSearch()
    }

    private fun forgetMatches() {
        matches = emptyList()
        searched.clear()
        pauseAt = searchMatches
    }

    /**
     * Searches what's loaded and not yet searched, a page at a time, then older pages from the server, until there are none or it
     * has found as many as it may hold.
     */
    private fun runSearch() {
        searchJob?.cancel()
        // Without a list yet, the search waits for it ([settle]); if it couldn't be loaded, it's stopped until resumed.
        search = if (ready || switching != null || olderError == null) SearchState.Running else SearchState.Stopped
        publish()
        if (!ready) return
        searchJob = viewModelScope.launch {
            while (search == SearchState.Running) {
                search = searchPage()
                publish()
            }
        }
    }

    /** Searches the next page of what's loaded, or loads an older one; gives where that leaves the search. */
    private suspend fun searchPage(): SearchState {
        val next = visible().filter { it.message.id !in searched }.take(PAGE_SIZE)
        return when {
            next.isEmpty() && !more -> SearchState.Done
            matches.size >= pauseAt -> SearchState.Paused
            next.isEmpty() -> if (fetchOlder()) SearchState.Running else SearchState.Stopped
            else -> {
                val keys = vaultKeys()
                val open = withContext(opening) { next.mapNotNull { opened[it.message.id] ?: openMessage(it, keys) } }
                searched += next.map { it.message.id }
                found(open)
                SearchState.Running
            }
        }
    }

    /** Adds those of [messages] the search finds to its matches, newest first, each once: of a topic the list shows, with every word. */
    private fun found(messages: List<OpenedMessage>) {
        val shown = followed()
        val news = messages.filter { it.topicId in shown && matchesSearch(it.payload, terms) }
        matches = (matches + news).distinctBy { it.id }.sortedByDescending { it.relay.seq ?: Long.MAX_VALUE }
    }

    /** How far the search has looked, counted from the list as it is, so it stays true as messages arrive and leave. */
    private fun progress(): SearchProgress? {
        val state = search ?: return null
        val looked = visible().filter { it.message.id in searched }
        return SearchProgress(state, looked.size, looked.minOfOrNull { it.message.createdAtMs })
    }

    /** Opens the messages near what's on screen and lets go of those far from it. */
    private fun openNearby() {
        openJob?.cancel()
        // A search holds its matches; what the list had open near the reader stays for when it ends.
        if (search != null) return
        openJob = viewModelScope.launch {
            val list = visible()
            val near = list.slice(nearby(window, NEAR, list.size)).filter { it.message.id !in opened }
            if (near.isNotEmpty()) {
                val keys = vaultKeys()
                keep(withContext(opening) { near.map { it to openMessage(it, keys) } }, keys)
            }
            val kept = list.slice(nearby(window, FAR, list.size)).map { it.message.id }.toSet()
            // While a new list is being made ready, what it opened must stay.
            if (switching == null) opened.keys.retainAll(kept)
            publish()
        }
    }

    /**
     * After the list changed: show it, open what came into view, and keep loading while a filtered list shows nothing (with no
     * rows on screen, the list can't say its end is near).
     */
    private fun afterChange() {
        publish()
        openNearby()
        if (search == null && ready && visible().isEmpty()) loadOlder()
    }

    private fun publish() {
        val names = vault.associate { it.topicId to it.name }
        val unmuted = vault.filter { !it.muted }
        val shown = visible()
        val progress = progress()
        val rows =
            if (progress != null) {
                matches.filter { it.id !in deleting && (!filter.unreadOnly || !it.read) }.map { InboxRow.Opened(it, names[it.topicId].orEmpty()) }
            } else {
                shown.map { entry ->
                    val id = entry.message.id
                    opened[id]?.let { InboxRow.Opened(it, names[it.topicId].orEmpty()) } ?: InboxRow.Sealed(id, entry.message.createdAtMs)
                }
            }
        mutableState.value =
            mutableState.value.copy(
                // The unmuted topics, then the muted ones, each in the vault's order.
                topics = (unmuted + vault.filter { it.muted }).map { InboxTopic(it.topicId, it.name, it.muted) },
                filter = chosen,
                rows = rows,
                list = lists,
                count = if (progress != null) rows.size else shown.size,
                more = more,
                loaded = ready || olderError != null,
                opening = slow && (switching != null || (!ready && olderError == null)),
                loadingOlder = loadingOlder,
                olderError = olderError,
                deleteError = deleteError,
                unmuting = unmuting,
                unmuteError = unmuteError,
                goneTopics = vault.filter { it.topicId in gone }.map { it.name },
                live = live,
                search = progress,
                empty = emptiness(rows.isEmpty(), unmuted.isEmpty(), progress),
            )
    }

    private fun emptiness(noRows: Boolean, allMuted: Boolean, progress: SearchProgress?): InboxEmpty? = when {
        vault.isEmpty() -> InboxEmpty.NoTopics
        allMuted && chosen.topic == null -> InboxEmpty.AllMuted
        !noRows -> null
        progress != null -> if (progress.state == SearchState.Running) null else InboxEmpty.NoMatches
        !ready || more || loadingOlder -> null
        filter.unreadOnly -> InboxEmpty.NothingUnread
        else -> InboxEmpty.NoMessages
    }

    /**
     * The messages of [list] the list shows for [shown]: of an unmuted topic the vault has, or of the topic picked even if it's
     * muted, that open, not still arriving or being deleted, unread if asked.
     */
    private fun visible(list: List<CachedMessage> = entries, shown: InboxFilter = filter): List<CachedMessage> {
        val followed = followed(shown)
        val hidden = unreadable + arriving + deleting
        return list.filter { it.message.topicId in followed && it.message.id !in hidden && (!shown.unreadOnly || !it.read) }
    }

    /** The topics the list shows for [shown]: the unmuted ones, and the one picked even if it's muted. */
    private fun followed(shown: InboxFilter = filter): Set<String> = vault.filter { !it.muted || it.topicId == shown.topic }.map { it.topicId }.toSet()

    private fun vaultKeys(): Map<String, VaultTopic> = vault.associateBy { it.topicId }

    companion object {
        /**
         * How many matches a search finds before it pauses, and again each time it's carried on: every match stays open, so one that
         * finds nearly everything would hold the whole history's plaintext. Counted between pages. The web's `SEARCH_MATCHES`.
         */
        const val SEARCH_MATCHES = 200

        val SEARCH_DELAY = 250.milliseconds

        /** How long making the list ready can take before it says so: quicker than this, the change looks instant. */
        val OPENING_DELAY = 250.milliseconds

        /** How long the connection may be down before the live dot says so; the web's `LIVE_GRACE_MS`. */
        val LIVE_GRACE = 1000.milliseconds

        /** Rows either side of the screen to have open: a page. */
        const val NEAR = PAGE_SIZE

        /** Past three pages from the screen, a message's plaintext goes. */
        const val FAR = PAGE_SIZE * 3

        /** How near the end the next page is asked for. */
        const val LOAD_AHEAD = 10
    }
}

/** Whether [event] took this message away: by its id, or with its topic. */
private fun RelayMessage.isGone(event: InboxEvent.Removed): Boolean {
    if (id in event.ids) return true
    val left = event.topics[topicId] ?: return false
    return (seq ?: 0) < left
}

private fun vaultOf(state: SessionState): List<VaultTopic> = (state as? SessionState.Unlocked)?.vault?.topics.orEmpty()

/** The indexes within [reach] rows of [window], inside a list of [size]. */
private fun nearby(window: IntRange, reach: Int, size: Int): IntRange = maxOf(0, window.first - reach)..minOf(size - 1, window.last + reach)
