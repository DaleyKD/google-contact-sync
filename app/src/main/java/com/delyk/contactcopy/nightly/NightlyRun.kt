package com.delyk.contactcopy.nightly

import android.content.ContentResolver
import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.ApplyResult
import com.delyk.contactcopy.contacts.Copier
import com.delyk.contactcopy.contacts.MatchStore

/**
 * One unattended copy. With nothing ticked by hand, applying adds and updates, and leaves deletions,
 * decisions and conflicts alone.
 */
fun runUnattended(
    resolver: ContentResolver,
    store: MatchStore,
    source: AccountRef,
    target: AccountRef,
    present: List<AccountRef>,
    onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
): Report {
    // Writing to an account that has left the phone would make contacts that belong to nothing.
    check(source in present) { "${source.name} is no longer on this phone." }
    check(target in present) { "${target.name} is no longer on this phone." }

    val copier = Copier(resolver, store, source, target)
    val preview = copier.preview()
    val result = copier.apply(preview, onProgress = onProgress)
    check(result == ApplyResult.Done) { "Contacts were changing. It will try again next time." }
    return report(preview.plan, copier.preview().plan)
}
