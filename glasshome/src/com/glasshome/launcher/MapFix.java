package com.glasshome.launcher;

import android.location.Location;
import android.location.LocationManager;
import android.content.SharedPreferences;
import android.os.SystemClock;

/** Keep only one position, never a trip history. */
final class MapFix {
    private Location best;
    private long written;
    static long age(Location l) {
        long dt=SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos();
        if(l.getElapsedRealtimeNanos()>0 && dt>=0) return dt/1000000L;
        long wall=System.currentTimeMillis()-l.getTime();
        return wall<0 ? Long.MAX_VALUE : wall;
    }
    static boolean valid(Location l) {
        return l!=null && Math.abs(l.getLatitude())<=90 && Math.abs(l.getLongitude())<=180
                && (l.getLatitude()!=0 || l.getLongitude()!=0);
    }
    static boolean precise(Location l) {
        return LocationManager.GPS_PROVIDER.equals(l.getProvider()) ||
                (l.hasAccuracy() && l.getAccuracy()<=50);
    }
    boolean accept(Location l) {
        if(!valid(l)) return false;
        if(best!=null) {
            long old=age(best), incoming=age(l);
            if(incoming>old+5000 || (old<20000 && precise(best) && !precise(l))) return false;
            if(old<15000 && incoming>=old && best.hasAccuracy() && l.hasAccuracy()
                    && best.getAccuracy()<l.getAccuracy()) return false;
            if(best.getTime()==l.getTime() && best.distanceTo(l)<1 && best.getAccuracy()==l.getAccuracy()) return false;
        }
        best=new Location(l);
        return true;
    }
    Location restore(SharedPreferences p) {
        if(!p.contains("lat"))return null;
        Location l=new Location("saved");
        l.setLatitude(Double.longBitsToDouble(p.getLong("lat",0)));
        l.setLongitude(Double.longBitsToDouble(p.getLong("lon",0)));
        l.setTime(p.getLong("time",0));
        return valid(l)?l:null;
    }
    void save(SharedPreferences p,boolean force) {
        long now=SystemClock.elapsedRealtime();
        if(best==null || (!force && written>0 && now-written<30000)) return;
        written=now;
        p.edit().putLong("lat",Double.doubleToLongBits(best.getLatitude()))
            .putLong("lon",Double.doubleToLongBits(best.getLongitude()))
            .putLong("time",best.getTime()).apply();
    }
}