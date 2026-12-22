package io.github.gabrielxyz404.gabiflix;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** O telemóvel ligou: continua o que ficou a meio. Desligado no manifesto; só se liga enquanto há transferências por fazer (a TV nunca o liga). */
public final class OfflineBoot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i != null && (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) && !MainActivity.isTv(c)) OfflineService.kick(c);
    }
}
