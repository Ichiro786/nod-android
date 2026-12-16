package io.github.ichiro786.nodandroid.data

/**
 * A nodpair://v1 link opened from outside the app, waiting for the owner's tap. It never connects by itself.
 * None of these print the token: [Pairing] has no data-class toString, and these aren't data classes either.
 */
internal sealed interface PairLinkOffer {
    /** Not a valid Nod pairing link. Nothing from it is kept. */
    data object Invalid : PairLinkOffer
    /** Unpaired: the pair form opens with the address and token filled in, and waits for Connect. */
    class New(val pair: Pairing) : PairLinkOffer
    /** Paired with another server, or this server with another token: confirm before replacing it. */
    class Replace(val current: String, val pair: Pairing) : PairLinkOffer
    /** Already paired with exactly this server and token. */
    class Same(val origin: String) : PairLinkOffer
}

internal fun pairLinkOffer(link: String?, current: Pairing?): PairLinkOffer {
    val pair = link?.let(Pairing::parse) ?: return PairLinkOffer.Invalid
    return when {
        current == null -> PairLinkOffer.New(pair)
        current.origin == pair.origin && current.token == pair.token -> PairLinkOffer.Same(pair.origin)
        else -> PairLinkOffer.Replace(current.origin, pair)
    }
}

/**
 * A fresh VIEW of a nodpair: link. A relaunch from Recents replays the task's original intent, so a link
 * that was already handled (or dismissed) doesn't come back.
 */
internal fun isPairLinkIntent(action: String?, scheme: String?, fromHistory: Boolean) =
    action == "android.intent.action.VIEW" && scheme.equals("nodpair", ignoreCase = true) && !fromHistory
