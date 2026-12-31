package com.delyk.contactcopy.contacts;

import android.accounts.AbstractAccountAuthenticator;
import android.accounts.Account;
import android.accounts.AccountAuthenticatorResponse;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;

/** Lets tests create accounts that exist only on the emulator. There is nothing to sign in to. */
public class FakeAuthenticatorService extends Service {
    @Override
    public IBinder onBind(Intent intent) {
        return new Authenticator(this).getIBinder();
    }

    private static class Authenticator extends AbstractAccountAuthenticator {
        Authenticator(Context context) {
            super(context);
        }

        @Override public Bundle editProperties(AccountAuthenticatorResponse r, String type) { return null; }
        @Override public Bundle addAccount(AccountAuthenticatorResponse r, String type, String tokenType, String[] features, Bundle options) { return null; }
        @Override public Bundle confirmCredentials(AccountAuthenticatorResponse r, Account account, Bundle options) { return null; }
        @Override public Bundle getAuthToken(AccountAuthenticatorResponse r, Account account, String tokenType, Bundle options) { return null; }
        @Override public String getAuthTokenLabel(String tokenType) { return null; }
        @Override public Bundle updateCredentials(AccountAuthenticatorResponse r, Account account, String tokenType, Bundle options) { return null; }
        @Override public Bundle hasFeatures(AccountAuthenticatorResponse r, Account account, String[] features) { return null; }
    }
}
