package io.xray.windowtest;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.Toast;
import java.util.*;

public final class WindowTest extends Activity {
    static final String MAPS="ru.yandex.yandexmaps";
    Panel panel;
    String result="Для проверки нажмите «В окне»";
    boolean free, pip, present;

    protected void onCreate(Bundle b){
        super.onCreate(b);
        panel=new Panel();
        setContentView(panel);
    }
    protected void onResume(){
        super.onResume();
        free=getPackageManager().hasSystemFeature("android.software.freeform_window_management");
        pip=getPackageManager().hasSystemFeature("android.software.picture_in_picture");
        present=getPackageManager().getLaunchIntentForPackage(MAPS)!=null;
        panel.invalidate();
    }
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus)getWindow().getDecorView().setSystemUiVisibility(5894);
    }
    void launch(boolean full){
        Intent i=getPackageManager().getLaunchIntentForPackage(MAPS);
        if(i==null){notice("Установите Яндекс Карты");return;}
        if(!full && Build.VERSION.SDK_INT<24){notice("Нужен Android 7 или новее");return;}
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try{
            ActivityOptions o=ActivityOptions.makeBasic();
            if(Build.VERSION.SDK_INT>=24){
                Rect bounds=full?new Rect(0,0,panel.getWidth(),panel.getHeight()):panel.target();
                int[] pos=new int[2];panel.getLocationOnScreen(pos);
                bounds.offset(pos[0],pos[1]);
                o.setLaunchBounds(bounds);
            }
            result=full?"Запрошен полный экран":"Запрошено окно справа";
            panel.invalidate();
            startActivity(i,o.toBundle());
        }catch(RuntimeException ex){notice("Отказ Android: "+ex.getClass().getSimpleName());}
    }
    void notice(String t){result=t;panel.invalidate();Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}

    final class Panel extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Typeface bold=Typeface.create("sans-serif-medium",Typeface.NORMAL);
        final int white=0xFFF9FAFF,soft=0xFFDCE8F7,navy=0xFF16283D,blue=0xFF637F9E;
        float scale=1,ox,oy;
        final RectF map=new RectF(857,40,1241,680),small=new RectF(70,520,421,603),large=new RectF(445,520,800,603);
        Panel(){super(WindowTest.this);setClickable(true);}
        Rect target(){
            return new Rect(Math.round(ox+map.left*scale),Math.round(oy+map.top*scale),
                    Math.round(ox+map.right*scale),Math.round(oy+map.bottom*scale));
        }
        void box(Canvas c,RectF r,int col,float radius){
            p.setColor(col);c.drawRoundRect(r,radius,radius,p);
        }
        void label(Canvas c,String s,float x,float y,float size,int color){
            p.setColor(color);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(bold);p.setTextSize(size);
            c.drawText(s,x,y-(p.descent()+p.ascent())/2,p);
        }
        void hand(Canvas c,float t,float length,float width,int color){
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(width);p.setColor(color);
            c.drawLine(230,232,230+(float)Math.sin(t*2*Math.PI)*length,232-(float)Math.cos(t*2*Math.PI)*length,p);
        }
        void clock(Canvas c,Calendar d){
            p.setColor(navy);c.drawCircle(230,232,162,p);
            for(int i=1;i<=60;i++){
                double a=i*Math.PI/30;
                float x=(float)Math.sin(a),y=-(float)Math.cos(a);
                if(i%5==0)label(c,""+(i/5),230+x*123,232+y*123,32,white);
                else {p.setStrokeWidth(2);p.setColor(0x88FFFFFF);c.drawLine(230+x*148,232+y*148,230+x*154,232+y*154,p);}
            }
            float sec=d.get(Calendar.SECOND)/60f,min=(d.get(Calendar.MINUTE)+sec)/60;
            hand(c,(d.get(Calendar.HOUR)+min)/12,80,10,white);hand(c,min,124,7,white);hand(c,sec,141,3,0xFFFFAB19);
            c.drawCircle(230,232,6,p);
        }
        void month(Canvas c,Calendar d){
            Locale ru=new Locale("ru");
            label(c,new java.text.SimpleDateFormat("LLLL yyyy",ru).format(d.getTime()).toUpperCase(ru),640,86,25,0xFFFFD1B9);
            String[] days={"ПН","ВТ","СР","ЧТ","ПТ","СБ","ВС"};
            for(int i=0;i<7;i++)label(c,days[i],502+i*46,140,18,soft);
            int today=d.get(Calendar.DAY_OF_MONTH);
            d.set(Calendar.DAY_OF_MONTH,1);
            int first=(d.get(Calendar.DAY_OF_WEEK)+5)%7,n=d.getActualMaximum(Calendar.DAY_OF_MONTH);
            for(int i=1;i<=n;i++){
                int k=first+i-1;
                float x=502+k%7*46,y=184+k/7*(first+n>35?40:48);
                if(i==today){p.setColor(0xFFFF493F);c.drawCircle(x,y,21,p);}
                label(c,""+i,x,y,23,i!=today&&k%7>4?soft:white);
            }
        }
        protected void onDraw(Canvas c){
            scale=Math.min(getWidth()/1280f,getHeight()/720f);
            ox=(getWidth()-1280*scale)/2;oy=(getHeight()-720*scale)/2;
            c.drawColor(0xFF415670);
            c.save();c.translate(ox,oy);c.scale(scale,scale);
            box(c,new RectF(38,40,422,424),blue,46);box(c,new RectF(448,40,832,424),blue,46);
            Calendar now=Calendar.getInstance();clock(c,now);month(c,now);
            box(c,new RectF(38,450,832,680),blue,46);
            label(c,"ПРОВЕРКА ОКНА   /   ANDROID "+Build.VERSION.RELEASE+"   ·   API "+Build.VERSION.SDK_INT,435,486,21,soft);
            box(c,small,0xFF1766CE,25);box(c,large,navy,25);
            label(c,"В окне",245,561,28,white);label(c,"На весь экран",622,561,28,white);
            label(c,result,435,639,21,white);
            box(c,map,navy,46);
            label(c,"Яндекс Карты",1049,151,35,white);
            Rect r=target();
            label(c,r.width()+" × "+r.height()+" px",1049,201,23,soft);
            label(c,"Оконный режим",1049,295,23,soft);
            label(c,free?"Заявлен системой":"Не заявлен",1049,340,29,free?0xFF8BF0CD:0xFFFFD1B9);
            label(c,"Картинка в картинке",1049,414,23,soft);
            label(c,pip?"Поддерживается":"Не заявлена",1049,456,26,white);
            label(c,present?"Нажмите для запуска":"Карты не найдены",1049,596,23,soft);
            c.restore();
            if(isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(1000);
        }
        int hit(MotionEvent e){
            float x=(e.getX()-ox)/scale,y=(e.getY()-oy)/scale;
            return small.contains(x,y)||map.contains(x,y)?1:large.contains(x,y)?2:0;
        }
        int down;
        public boolean onTouchEvent(MotionEvent e){
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN: down=hit(e);break;
                case MotionEvent.ACTION_CANCEL: down=0;break;
                case MotionEvent.ACTION_UP:
                    if(down!=0&&down==hit(e)) launch(down==2);
                    down=0;break;
            }
            return true;
        }
    }
}