package com.glasshome.launcher;

import android.view.*;
import android.widget.FrameLayout;
import android.graphics.Outline;
import android.content.*;
import android.database.*;
import android.os.*;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Instances;
import java.util.*;

final class Dashboard extends FrameLayout {
    final StandBy.ClockView face;
    final LiveMap map;
    final TripPane trip;
    boolean expanded;
    void expand(boolean open) {
        if(expanded==open)return;
        expanded=open;
        face.setVisibility(open?GONE:VISIBLE);
        trip.invalidateOutline();
        trip.refresh();
        requestLayout();
    }
    final MainActivity host;
    float x0,y0;
    int zone;
    final Agenda agenda;
    Dashboard(MainActivity a) {
        super(a);
        host=a;
        face=new StandBy.ClockView(a,StandBy.WIDGETS);
        face.dashboard=true;
        addView(face,new LayoutParams(-1,-1));
        map=new LiveMap(a);
        map.dashboard=true;
        trip=new TripPane(this);
        trip.setOutlineProvider(new ViewOutlineProvider(){
            public void getOutline(View v, Outline o){
                o.setRoundRect(0,0,v.getWidth(),v.getHeight(),expanded?0:v.getWidth()*.12f);
            }
        });
        trip.setClipToOutline(true);
        addView(trip,new LayoutParams(1,1));
        agenda=new Agenda(a,face);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec), h=MeasureSpec.getSize(heightSpec);
        float gap=Math.min(w,h)*.035f;
        float side=Math.min((w*.94f-2*gap)/3,(h*.9f-gap)/1.6f);
        LayoutParams p=(LayoutParams)trip.getLayoutParams();
        p.width=Math.max(1,Math.round(side));
        p.height=Math.round(side*1.6f+gap);
        p.leftMargin=Math.round(w/2f+side/2+gap);
        p.topMargin=Math.round((h-side*1.6f-gap)/2);
        if(expanded){p.leftMargin=p.topMargin=0;p.width=w;p.height=h;}
        super.onMeasure(widthSpec,heightSpec);
    }
    void digital(boolean on){
        if(on==(face.style==StandBy.DIGITAL)) return;
        face.setStyle(on?StandBy.DIGITAL:StandBy.WIDGETS);
        trip.setVisibility(on?GONE:VISIBLE);
        setAlpha(.45f);
        animate().alpha(1).setDuration(180).start();
    }
    public boolean onInterceptTouchEvent(MotionEvent e){return false;}
    public boolean onTouchEvent(MotionEvent e){
        float x=e.getX(), y=e.getY();
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            x0=x; y0=y; zone=face.dragZone(x,y);
        } else if(a==MotionEvent.ACTION_CANCEL){
            face.cancelSlider(zone); zone=0;
        } else if(zone!=0){
            if(a==MotionEvent.ACTION_MOVE || a==MotionEvent.ACTION_UP) face.drag(zone,x,a==MotionEvent.ACTION_UP);
        } else if(a==MotionEvent.ACTION_UP){
            float dx=Math.abs(x-x0), dy=y0-y;
            if(face.style==StandBy.DIGITAL) digital(false);
            else if(dy>Ui.dp(48) && dy>dx*1.3f) host.showApps();
            else if(Math.max(dx,Math.abs(dy))<Ui.dp(18)){
                if(face.clockArea.contains(x,y)) digital(true);
                else if(face.dateArea.contains(x,y)) agenda.open();
                else if(face.coverArea.contains(x,y)) host.yandexMusic();
                else face.tap(x,y);
            }
        }
        return true;
    }
    void resume(){trip.refresh(); agenda.start(); map.invalidate();}
    void pause(){agenda.stop();}
    protected void onDetachedFromWindow(){pause(); super.onDetachedFromWindow();}
}

final class Agenda {
    static final int REQUEST=5820;
    final MainActivity host;
    final StandBy.ClockView face;
    final Handler ui=new Handler(Looper.getMainLooper());
    final ContentResolver resolver;
    int generation;
    boolean started, observing, pending;
    final Runnable reload=new Runnable(){public void run(){load();}};
    final ContentObserver observer=new ContentObserver(ui){
        public void onChange(boolean self){
            ui.removeCallbacks(reload);
            ui.postDelayed(reload,500);
        }
    };
    Agenda(MainActivity h, StandBy.ClockView v){host=h;face=v;resolver=h.getContentResolver();}
    boolean allowed(){return host.checkCallingOrSelfPermission(android.Manifest.permission.READ_CALENDAR)==0;}
    void start(){
        started=true;
        if(!allowed()){face.eventDays=0;return;}
        if(!observing) try{
            resolver.registerContentObserver(CalendarContract.CONTENT_URI,true,observer);
            observing=true;
        }catch(RuntimeException ignored){}
        load();
    }
    void stop(){
        started=false; generation++;
        ui.removeCallbacks(reload);
        if(observing){resolver.unregisterContentObserver(observer);observing=false;}
    }
    void open(){
        if(!allowed()){
            if(Build.VERSION.SDK_INT>=23) host.requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR},REQUEST);
            else message("Разрешите чтение календаря в настройках приложения.");
            return;
        }
        pending=true;
        if(started) load();
    }
    void message(String body){
        if(!host.isFinishing() && !host.isDestroyed())
            new android.app.AlertDialog.Builder(host,android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Ближайшие события").setMessage(body).setPositiveButton("Закрыть",null).show();
    }
    void load(){
        if(!started || !allowed())return;
        ui.removeCallbacks(reload);
        ui.postDelayed(reload,900000);
        final int id=++generation;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable(){public void run(){
            Calendar month=Calendar.getInstance();
            int key=month.get(Calendar.YEAR)*12+month.get(Calendar.MONTH);
            month.set(Calendar.DAY_OF_MONTH,1);
            month.set(Calendar.HOUR_OF_DAY,0);
            month.set(Calendar.MINUTE,0);month.set(Calendar.SECOND,0);month.set(Calendar.MILLISECOND,0);
            Calendar limit=(Calendar)month.clone();limit.add(Calendar.MONTH,2);
            android.net.Uri.Builder uri=Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(uri,month.getTimeInMillis()-86400000L);
            ContentUris.appendId(uri,limit.getTimeInMillis()+86400000L);
            int days=0, count=0;
            StringBuilder rows=new StringBuilder();
            Calendar day=(Calendar)month.clone();
            java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("dd MMM, HH:mm",new Locale("ru"));
            java.text.SimpleDateFormat full=new java.text.SimpleDateFormat("dd MMM",new Locale("ru"));
            full.setTimeZone(TimeZone.getTimeZone("UTC"));
            try(Cursor c=resolver.query(uri.build(),new String[]{Instances.BEGIN,Instances.END,Instances.ALL_DAY,Instances.TITLE},
                    Instances.VISIBLE+"=1",null,Instances.BEGIN+" ASC")){
                if(c==null)throw new IllegalStateException();
                while(c.moveToNext()){
                    long from=c.getLong(0),to=Math.max(from+1,c.getLong(1));
                    boolean all=c.getInt(2)!=0;
                    day.setTimeZone(all?TimeZone.getTimeZone("UTC"):TimeZone.getDefault());
                    day.setTimeInMillis(Math.max(from,month.getTimeInMillis()-86400000L));
                    for(int i=0;i<35 && day.getTimeInMillis()<to;i++){
                        if(day.get(Calendar.YEAR)*12+day.get(Calendar.MONTH)==key)
                            days|=1<<day.get(Calendar.DAY_OF_MONTH);
                        day.add(Calendar.DAY_OF_MONTH,1);
                        day.set(Calendar.HOUR_OF_DAY,0);day.set(Calendar.MINUTE,0);day.set(Calendar.SECOND,0);day.set(Calendar.MILLISECOND,0);
                    }
                    long now=System.currentTimeMillis();
                    if(all)now+=TimeZone.getDefault().getOffset(now);
                    if(to>now && count++<12){
                        rows.append(all?full.format(new Date(from))+" · весь день":fmt.format(new Date(from)))
                            .append("\n").append(c.isNull(3)?"Без названия":c.getString(3)).append("\n\n");
                    }
                }
            }catch(RuntimeException ex){days=0;rows.setLength(0);rows.append("Календарь недоступен. Проверьте разрешение и синхронизацию DAVx⁵.");}
            final int bits=days;
            final String result=rows.length()==0?"До конца следующего месяца событий нет. Проверьте синхронизацию календаря.":rows.toString().trim();
            ui.post(new Runnable(){public void run(){
                if(!started || id!=generation)return;
                face.eventMonth=key;face.eventDays=bits;face.invalidate();
                if(pending){pending=false;message(result);}
            }});
        }});
    }
}
