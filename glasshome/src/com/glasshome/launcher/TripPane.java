package com.glasshome.launcher;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class TripPane extends FrameLayout {
    final Dashboard dash;
    final MainActivity host;
    final SharedPreferences prefs;
    final TextView home,work,collapse,search,stop,turn,summary;
    final LinearLayout places;
    final Runnable tick=new Runnable(){public void run(){
        if(isShown() && getWindowVisibility()==VISIBLE) refresh();
        postDelayed(this,1000);
    }};
    TripPane(final Dashboard d){
        super(d.host);
        dash=d;host=d.host;prefs=host.getSharedPreferences("trip_places",0);
        addView(d.map,new LayoutParams(-1,-1));
        d.map.onMapTap=new Runnable(){public void run(){if(!dash.expanded)dash.expand(true);}};
        places=new LinearLayout(host);
        home=chip("Дом");work=chip("Работа");
        for(final TextView v:new TextView[]{home,work}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);
            lp.setMargins(dp(4),0,dp(4),0);places.addView(v,lp);
            v.setOnClickListener(new OnClickListener(){public void onClick(View x){favorite(v.getText().toString(),false);}});
            v.setOnLongClickListener(new OnLongClickListener(){public boolean onLongClick(View x){favorite(v.getText().toString(),true);return true;}});
        }
        place(places,Gravity.TOP|Gravity.CENTER_HORIZONTAL,322,25);
        turn=chip("");summary=chip("");
        place(turn,Gravity.TOP|Gravity.CENTER_HORIZONTAL,332,25);
        place(summary,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,324,45);
        collapse=chip("‹  Свернуть");search=chip("Куда?");stop=chip("Завершить");
        place(collapse,Gravity.TOP|Gravity.LEFT,163,25);
        place(search,Gravity.TOP|Gravity.RIGHT,135,25);
        place(stop,Gravity.BOTTOM|Gravity.RIGHT,163,45);
        collapse.setOnClickListener(new OnClickListener(){public void onClick(View v){dash.expand(false);}});
        search.setOnClickListener(new OnClickListener(){public void onClick(View v){pick(null);}});
        stop.setOnClickListener(new OnClickListener(){public void onClick(View v){RouteHub.end();refresh();}});
        OnClickListener open=new OnClickListener(){public void onClick(View v){dash.expand(true);}};
        turn.setOnClickListener(open);summary.setOnClickListener(open);
        refresh();
    }
    int dp(int n){return Ui.dp(n);}
    void place(View v,int gravity,int w,int margin){
        LayoutParams p=new LayoutParams(dp(w),dp(62),gravity);
        p.setMargins(dp(18),dp(margin),dp(18),dp(margin));addView(v,p);
    }
    TextView chip(String t){
        TextView v=new TextView(host);
        v.setText(t);v.setGravity(Gravity.CENTER);v.setTextColor(0xFFFFFFFF);
        v.setTypeface(Ui.SEMI);v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setPadding(dp(9),0,dp(9),0);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,dp(21));
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xF0172B43);
        bg.setCornerRadius(dp(25));bg.setStroke(1,0x55FFFFFF);v.setBackground(bg);
        return v;
    }
    protected void onAttachedToWindow(){super.onAttachedToWindow();post(tick);}
    protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
    static String distance(double m){
        return m<1000?Math.round(m)+" м":String.format(new Locale("ru"),"%.1f км",m/1000);
    }
    static String instruction(RouteHub.Step s){
        String m=s.modifier==null?"":s.modifier;
        if("arrive".equals(s.type))return "Финиш";
        if(s.type.contains("roundabout")||"rotary".equals(s.type))return s.exit>0?"Съезд "+s.exit:"Круг";
        if(m.contains("uturn"))return "Разворот";
        if(m.contains("left"))return "Налево";
        if(m.contains("right"))return "Направо";
        return "Прямо";
    }
    void refresh(){
        boolean route=RouteHub.dest!=null,full=dash.expanded;
        places.setVisibility(route?GONE:VISIBLE);
        collapse.setVisibility(full?VISIBLE:GONE);search.setVisibility(full?VISIBLE:GONE);
        stop.setVisibility(full&&route?VISIBLE:GONE);
        turn.setVisibility(route?VISIBLE:GONE);summary.setVisibility(route?VISIBLE:GONE);
        if(!route)return;
        Location l=LiveMap.lastLocation();
        String a,b;
        if(!dash.map.permitted||l==null||MapFix.age(l)>120000){a="Ожидание геопозиции";b=RouteHub.dest.name;}
        else if(!RouteHub.active()){
            a=RouteHub.busy?"Строим маршрут…":"Маршрут недоступен";
            b=RouteHub.dest.name;
        }else{
            RouteHub.Step step=RouteHub.nextStep();
            a=RouteHub.busy?"Перестроение…":step==null?RouteHub.dest.name:
                instruction(step)+"  ·  "+distance(Math.max(0,step.at-RouteHub.doneM));
            b="≈ "+Math.max(1,Math.round(RouteHub.remainingS()/60))+" мин   ·   "+distance(RouteHub.remainingM());
        }
        if(!a.contentEquals(turn.getText()))turn.setText(a);
        if(!b.contentEquals(summary.getText()))summary.setText(b);
    }
    void favorite(final String key,boolean edit){
        if(!edit && prefs.contains(key+"Lat")){
            start(new RouteHub.Place(key,"",Double.longBitsToDouble(prefs.getLong(key+"Lat",0)),Double.longBitsToDouble(prefs.getLong(key+"Lon",0))));
        }else pick(key);
    }
    void start(RouteHub.Place p){
        RouteHub.go(host,p,false);dash.map.invalidate();refresh();
    }
    void use(String key,RouteHub.Place p){
        if(key!=null){
            prefs.edit().putLong(key+"Lat",Double.doubleToLongBits(p.lat)).putLong(key+"Lon",Double.doubleToLongBits(p.lon)).apply();
            Toast.makeText(host,key+" · сохранено",Toast.LENGTH_SHORT).show();
            p=new RouteHub.Place(key,"",p.lat,p.lon);
        }
        start(p);
    }
    void pick(final String key){
        final EditText field=new EditText(host);field.setSingleLine();
        field.setHint("Город, адрес или широта, долгота");
        field.setTextColor(0xFFFFFFFF);field.setHintTextColor(0xFFBBBBBB);
        final AlertDialog dialog=new AlertDialog.Builder(host,AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(key==null?"Куда едем?":key+" · сохранить и поехать")
            .setMessage("Поиск адреса онлайн через Photon / Nominatim. Для расчёта пути координаты отправляются в OSRM. Без учёта пробок.")
            .setView(field).setPositiveButton("Найти",null)
            .setNegativeButton("Отмена",null).setNeutralButton("Я здесь",null).create();
        dialog.show();
        dialog.getButton(-3).setOnClickListener(new OnClickListener(){public void onClick(View v){
            Location l=LiveMap.lastLocation();
            if(l==null||MapFix.age(l)>120000||!dash.map.permitted){field.setError("Нет свежих координат");return;}
            if(key==null){field.setError("Укажите другой пункт назначения");return;}
            prefs.edit().putLong(key+"Lat",Double.doubleToLongBits(l.getLatitude())).putLong(key+"Lon",Double.doubleToLongBits(l.getLongitude())).apply();
            dialog.dismiss();Toast.makeText(host,key+" · сохранено",Toast.LENGTH_SHORT).show();
        }});
        if(key==null)dialog.getButton(-3).setVisibility(GONE);
        dialog.getButton(-1).setOnClickListener(new OnClickListener(){public void onClick(final View v){
            String q=field.getText().toString().trim();
            if(q.length()<3){field.setError("Введите адрес");return;}
            String[] pair=q.split(",");
            if(pair.length==2)try{
                double lat=Double.parseDouble(pair[0].trim()),lon=Double.parseDouble(pair[1].trim());
                if(!(Math.abs(lat)<=90&&Math.abs(lon)<=180)){field.setError("Проверьте координаты");return;}
                dialog.dismiss();use(key,new RouteHub.Place("Точка на карте","",lat,lon));return;
            }catch(NumberFormatException ignored){}
            v.setEnabled(false);dialog.setMessage("Поиск…");
            RouteHub.search(q,new RouteHub.Found(){public void onFound(final List<RouteHub.Place> list,String error){
                if(!dialog.isShowing()||host.isFinishing()||host.isDestroyed())return;
                v.setEnabled(true);
                if(list.isEmpty()){dialog.setMessage("Нет результатов. Проверьте адрес и интернет.");return;}
                String[] labels=new String[list.size()];
                for(int i=0;i<list.size();i++){RouteHub.Place p=list.get(i);labels[i]=p.name+"  "+p.detail;}
                dialog.dismiss();
                new AlertDialog.Builder(host,AlertDialog.THEME_DEVICE_DEFAULT_DARK).setTitle("Выберите место")
                    .setItems(labels,new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int i){use(key,list.get(i));}}).show();
            }});
        }});
    }
}