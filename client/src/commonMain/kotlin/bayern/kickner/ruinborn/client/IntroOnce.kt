package bayern.kickner.ruinborn.client

/**
 * Whether the intro film is shown (E-147): only once, at the very first start before anybody has logged in. Whoever has chosen a server already knows
 * the game, so an update never brings it up.
 */
class IntroOnce(private val store: KeyValueStore) {
    val wanted: Boolean get() = store.get(SEEN) == null && ServerSelection(store).server == null

    /** Before it starts, so that a film that cannot be played does not come back forever. */
    fun seen() = store.put(SEEN, "true")

    /** Nobody has seen it: the window is built anew and the film begins again. */
    fun again() = store.put(SEEN, null)

    private companion object {
        const val SEEN = "intro"
    }
}
