package com.gbros.tabslite.view.account

import androidx.lifecycle.LiveData
import com.gbros.tabslite.data.AccountRepository
import java.util.Date

interface IAccountViewState {
    /**
     * The signed in account's email address, or null if nobody is signed in
     */
    val signedInEmail: LiveData<String?>

    /**
     * Whether someone is signed in
     */
    val isSignedIn: LiveData<Boolean>

    /**
     * Whether the signed in account has an active Plus subscription
     */
    val isPlus: LiveData<Boolean>

    /**
     * When the current Plus subscription period ends
     */
    val plusExpiresAt: LiveData<Date?>

    /**
     * Whether Plus was granted with no end date, so there's no expiry to show
     */
    val plusHasNoEndDate: LiveData<Boolean>

    /**
     * Whether the account has a Google Play subscription to manage
     */
    val hasPlaySubscription: LiveData<Boolean>

    /**
     * The localized yearly price of Plus, or null if Plus can't be bought on this device
     */
    val plusPrice: LiveData<String?>

    /**
     * Whether this device bought Plus but it hasn't been linked to an account yet
     */
    val hasUnlinkedPurchase: LiveData<Boolean>

    /**
     * Progress of linking this device's purchase to the signed in account
     */
    val linkState: LiveData<AccountRepository.LinkState>

    /**
     * The address a sign-in link was just emailed to, or null if none was sent
     */
    val emailLinkSentTo: LiveData<String?>

    /**
     * Whether a sign-in link opened the app on a device that didn't request it, so the user needs
     * to enter their email address to finish signing in
     */
    val needsEmailToFinishSignIn: LiveData<Boolean>

    /**
     * Whether a sign-in, sign-out or account deletion is in progress
     */
    val isBusy: LiveData<Boolean>

    /**
     * The last error to show, or null
     */
    val errorMessage: LiveData<String?>
}
