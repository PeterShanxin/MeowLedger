package paw;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.json.JSONObject;

/** Render the shared view directly. Only chart geometry uses floating point. */
final class Report {
  static void fact(Main a, LinearLayout parent, String label, String value) {
    LinearLayout column=a.box(parent,false);
    if(!a.large()) a.expand(column);
    a.text(column,label,13,a.muted,false);
    TextView v=a.text(column,value,16,a.ink,true);
    v.setMinHeight(a.dp(30));
    a.moneyLine(v);
  }

  static void trend(Main a, boolean income) {
    JSONObject data=a.data, map=data.optJSONObject(income?"earnings":"days");
    LocalDate start=LocalDate.parse(Main.s(data,"start")), end=LocalDate.parse(Main.s(data,"end"));
    long days=ChronoUnit.DAYS.between(start,end)+1, spent=Main.minor(data,"spent");
    LinearLayout facts=a.box(a.main,!a.large());
    fact(a,facts,a.u("结余", "Net"),a.signed(Main.minor(data,"income")-spent));
    fact(a,facts,a.u("日均净支出", "Daily avg."),Ledger.money((spent+Long.signum(spent)*(days/2))/days));
    fact(a,facts,a.u("支出分类", "Categories"),""+data.optJSONObject("categories").length());
    a.rule(a.main,a.line,0);
    LinearLayout bar=a.box(a.main,!a.large());
    String caption=(a.yearly()?a.u("每月", "Monthly "):a.u("每日", "Daily "))+(income?a.u("收入", "Income"):a.u("净支出", "Net spend"));
    TextView title=a.text(bar,caption,17,a.ink,true);
    if(!a.large()) a.expand(title);
    TextView switcher=a.btn(bar,income?a.u("净支出", "Net spend"):a.u("收入", "Income"),false,()->{a.byIncome=!income;a.draw();});
    switcher.setContentDescription(income?a.u("切换到净支出", "Show spending"):a.u("切换到收入", "Show income"));
    String[] keys=new String[a.yearly()?12:(int)days];
    long[] values=new long[keys.length];
    int peak=0;
    for(int i=0;i<keys.length;i++) {
      keys[i]=a.yearly()?YearMonth.from(start).plusMonths(i).toString():start.plusDays(i).toString();
      values[i]=Main.minor(map,keys[i]);
      if(Math.abs(values[i])>Math.abs(values[peak])) peak=i;
    }
    TextView value=a.text(a.main,"",14,a.ink,true);
    value.setGravity(Gravity.CENTER);
    a.moneyType(value,true);
    SeekBar plot=new SeekBar(a) {
      final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
      final Path path=new Path();
      protected synchronized void onDraw(Canvas c) {
        long lo=0,hi=0;
        for(long v:values){lo=Math.min(lo,v); hi=Math.max(hi,v);}
        float dx=(getWidth()-2*a.dp(9))/(float)(values.length-1);
        float scale=(getHeight()-2*a.dp(10))/(float)Math.max(1,hi-lo);
        float base=a.dp(10)+hi*scale;
        p.setColor(a.line);
        p.setStrokeWidth(a.dp(1));
        c.drawLine(0,base,getWidth(),base,p);
        path.rewind();
        for(int i=0;i<values.length;i++){
          float x=a.dp(9)+i*dx,y=base-values[i]*scale;
          if(i==0) path.moveTo(x,y); else path.lineTo(x,y);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(a.accent);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(a.dp(2));
        c.drawPath(path,p);
        float x=a.dp(9)+dx*getProgress();
        p.setColor(a.muted);
        p.setStrokeWidth(a.dp(1));
        c.drawLine(x,0,x,getHeight(),p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(a.accent);
        c.drawCircle(x,base-values[getProgress()]*scale,a.dp(5),p);
      }
    };
    plot.setPadding(a.dp(9),0,a.dp(9),0);
    plot.setMax(keys.length-1);
    plot.setBackground(null);
    plot.setProgress(peak);
    Runnable update=()->{
      int i=plot.getProgress();
      value.setText(keys[i]+"   "+Ledger.money(values[i]));
      plot.setContentDescription(caption+" "+value.getText());
      plot.invalidate();
    };
    plot.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
      public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){update.run();}
      public void onStartTrackingTouch(SeekBar bar){}
      public void onStopTrackingTouch(SeekBar bar){}
    });
    a.main.addView(plot,-1,a.dp(122));
    update.run();
    a.pair(a.main,keys[0].substring(5),keys[keys.length-1].substring(5));
  }

  static void categories(Main a,JSONObject map,boolean income) {
    a.text(a.main,income?a.u("收入来源", "Income sources"):a.u("分类净支出", "Spending by category"),18,a.ink,true);
    List<String> names=new ArrayList<>();
    for(Iterator<String> it=map.keys();it.hasNext();) names.add(it.next());
    names.sort((x,y)->Long.compare(Main.minor(map,y),Main.minor(map,x)));
    if(names.isEmpty()) { a.text(a.main,a.u("暂无数据", "No data"),15,a.muted,false);return; }
    long sum=0;
    for(String name:names) sum+=Math.max(0,Main.minor(map,name));
    final long total=sum;
    int[] colors={a.accent,0xffda924e,0xff608bd1,0xffad769c,0xff87aa74,0xff9383cb};
    if(total>0) a.main.addView(new View(a){
      final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
      protected void onDraw(Canvas c) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(a.dp(17));
        float x=getWidth()/2f, y=getHeight()/2f,r=y-a.dp(12),deg=-90;
        for(int i=0;i<names.size();i++){
          float sweep=Math.max(0,Main.minor(map,names.get(i)))*360f/total;
          p.setColor(colors[i%colors.length]);
          c.drawArc(x-r,y-r,x+r,y+r,deg,sweep,false,p);
          deg+=sweep;
        }
      }
    },-1,a.dp(130));
    for(int i=0;i<names.size();i++){
      String name=names.get(i);
      long cents=Main.minor(map,name);
      LinearLayout row=a.box(a.main,true);
      a.text(row,"●",15,colors[i%colors.length],false).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      LinearLayout info=a.box(row,false);
      a.expand(info);
      String share=cents>0?String.format(Locale.ROOT,"%.1f%%",100.0*cents/total):"";
      String amount=Ledger.money(cents);
      boolean stack=a.large() || amount.length()>11;
      LinearLayout line=a.box(info,!stack);
      TextView label=a.text(line,name,15,a.ink,false);
      if(!stack) a.expand(label);
      a.text(line,share,13,a.muted,false).setGravity(Gravity.END);
      a.text(line,amount,16,a.ink,true).setGravity(Gravity.END);
      a.pad(row,0,3);
    }
  }
}
