package paw;

import android.app.Dialog;
import android.net.Uri;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.*;
import static paw.Main.*;

/** Own the selected bytes only for this dialog. Do not pass a path to the ledger. */
final class ImportSheet {
  final Main a;
  final Uri uri;
  final boolean template;
  byte[] bytes;
  final Migration.Session session=new Migration.Session();
  String currency,zone="Asia/Singapore",date="yyyy-MM-dd";
  JSONObject map;
  ImportSheet(Main host,Uri file,boolean isTemplate){
    a=host;uri=file;template=isTemplate;currency=a.currency;
  }
  String u(String cn,String en){return a.u(cn,en);}
  // A closed dialog must not keep a validated file alive via its button listeners.
  LinearLayout sheet(String title){
    LinearLayout body=a.sheet(title);
    a.dialog.setOnDismissListener(closed->{if(closed==a.dialog)a.dialog=null;});
    return body;
  }
  TextView choice(LinearLayout b,String label,String[] values,String selected){
    a.text(b,label,14,a.muted,false);
    TextView v=a.pick(b,label,values,selected);
    v.setContentDescription(label+" · "+selected);
    v.addTextChangedListener(new android.text.TextWatcher(){
      public void beforeTextChanged(CharSequence s,int i,int n,int after){}
      public void onTextChanged(CharSequence s,int i,int n,int count){v.setContentDescription(label+" · "+s);}
      public void afterTextChanged(android.text.Editable text){}
    });
    return v;
  }
  void options(){
    LinearLayout b=sheet(u("导入设置","Import settings"));
    TextView c=choice(b,u("账本币种","Ledger currency"),a.currencies,currency);
    Set<String> zones=new LinkedHashSet<>(Arrays.asList("Asia/Singapore","Asia/Shanghai","Asia/Kuala_Lumpur","UTC",ZoneId.systemDefault().getId()));
    zones.addAll(new TreeSet<>(ZoneId.getAvailableZoneIds()));
    TextView z=choice(b,u("时区","Time zone"),zones.toArray(new String[0]),zone);
    TextView d=choice(b,u("表格日期","Table dates"),ImportTable.DATES.toArray(new String[0]),date);
    a.btn(b,u("预览","Preview"),true,()->{
      currency=a.val(c);zone=a.val(z);date=a.val(d);run(null,"",false);
    });
  }
  void mapping(JSONArray headers){
    LinearLayout b=sheet(u("匹配表格列","Map columns"));
    String[] labels={u("日期","Date"),u("分类","Category"),u("金额","Amount"),
        u("类型 · 留空时负数为支出","Type · omit for signed amounts"),
        u("备注","Note"),u("账户","Wallet"),u("币种","Currency")};
    String[] columns=new String[headers.length()+1];
    columns[0]="—";
    for(int i=1;i<columns.length;i++)columns[i]=i+" · "+headers.optString(i-1);
    TextView[] selected=new TextView[labels.length];
    for(int i=0;i<labels.length;i++)
      selected[i]=choice(b,labels[i],columns,columns[map==null?0:map.optInt(ImportTable.FIELDS[i],-1)+1]);
    a.btn(b,u("导入设置","Import settings"),false,this::options);
    a.btn(b,u("预览","Preview"),true,()->{
      Object[] values=new Object[labels.length*2];
      for(int i=0;i<labels.length;i++){
        values[i*2]=ImportTable.FIELDS[i];
        values[i*2+1]=Arrays.asList(columns).indexOf(selected[i].getText().toString())-1;
      }
      map=json(values);
      run(null,"",false);
    });
  }
  void run(JSONObject preview,String resolution,boolean partial){
    boolean write=preview!=null;
    String title=write?u("正在导入…","Importing…"):u("正在检查…","Checking…");
    LinearLayout busy=sheet(title);
    Dialog current=a.dialog;
    if(write)a.hold();
    ProgressBar progress=new ProgressBar(a);
    progress.setContentDescription(title);
    progress.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
    busy.addView(progress);
    a.async(()->{
      try {
        if(bytes==null)bytes=a.read(uri,Ledger.LIMIT);
        JSONObject params=json("template",template,"en",a.english,"currency",currency,"zone",zone,
            "dateFormat",date,"mapping",map,"preview",write?s(preview,"preview"):"",
            "choice",resolution,"partial",partial);
        if(map==null)params.remove("mapping");
        params.put("confirm",write);
        return a.ledger.call(write?"import":"preview",params,bytes,session);
      } catch(Exception e) {
        return json("problem", e instanceof IllegalArgumentException ?
            a.statusText(e.getMessage()) : u("无法读取文件，请核对格式","Cannot read file. Check the format."));
      }
    },r->{
      boolean open=current==a.dialog && current.isShowing();
      // A finished write always shows its result, even if something else closed the sheet.
      if(!open && !write)return;
      if(open)current.dismiss();
      if(r.has("problem")){
        LinearLayout b=sheet(u("未导入","Nothing imported"));
        a.text(b,s(r,"problem"),16,a.ink,false);
        if(!template)a.btn(b,u("导入设置","Import settings"),false,this::options);
        if(map!=null)a.btn(b,u("重新匹配","Map again"),false,()->{map=null;run(null,"",false);});
        a.btn(b,u("重新选择文件","Choose file"),true,()->{a.dialog.dismiss();a.open(template?14:13,"*/*");});
      } else if(write){
        bytes=null;
        if(r.optBoolean("migration")){
          a.month=YearMonth.parse(s(r,"last").substring(0,7));a.page=a.offset=0;
          a.query=a.filter=a.accountFilter=a.selectedDay="";
          a.currency=currency;
        }
        a.refresh();a.show(u("已新增 ","Added ")+r.optInt("added")+u(" 条"," entries"));
      } else if(r.has("headers"))mapping(r.optJSONArray("headers"));
      else if(r.optBoolean("migration"))review(r);
      else a.confirm(template?u("模板无校验码","Unverified template"):u("备份校验通过","Backup verified"),
          u("新增 ","New ")+r.optInt("added")+u(" 条，跳过 "," , skip ")+r.optInt("skipped")+u(" 条。确认合并？"," . Merge?"),
          ()->run(r,"",false));
    });
  }
  void review(JSONObject r){
    LinearLayout b=sheet(u("导入预览","Import preview"));
    int n=r.optInt("added"), overlaps=r.optInt("overlaps");
    a.text(b,s(r,"format")+"　"+String.format(Locale.ROOT,"%,d",r.optInt("count"))+u(" 笔"," entries"),24,a.ink,true);
    a.text(b,s(r,"first")+" – "+s(r,"last"),15,a.muted,false);
    LinearLayout where=a.card(b,a.paper);
    a.pad(where,a.skin==2?0:16,2);
    a.item(where,0,u("币种和时区","Currency and zone"),currency+" · "+zone,this::options);
    LinearLayout sum=a.card(b,a.paper);
    a.pair(sum,u("支出","Expenses"),grouped(r,"expense"));
    a.pair(sum,u("收入","Income"),grouped(r,"income"));
    a.rule(sum,a.line,0);
    a.pair(sum,u("确定新增","New"),""+(n-overlaps));
    if(r.optInt("skipped")>0)a.pair(sum,u("已导入","Already imported"),s(r,"skipped"));
    if(r.optInt("missing")>0)a.pair(sum,u("原图缺失","Missing photos"),s(r,"missing"));
    if(r.optInt("repeats")>0)a.pair(sum,u("同内容记录 · 保留","Repeated rows kept"),s(r,"repeats"));
    if("XLS".equals(s(r,"format")))a.text(b,u("仅含日期。另有完整 ZIP 时建议先导入 ZIP。","Dates only. Import the full ZIP first if available."),14,a.muted,false);
    if(r.optInt("changed")>0){
      a.pair(b,u("原记录有变动 · 请核对","Source changes · review first"),s(r,"changed"));return;
    }
    if(n==0){a.btn(b,u("完成","Done"),true,()->a.dialog.dismiss());return;}
    String skipped=s(r,"unsupported");
    CheckBox partial=skipped.isEmpty()?null:a.option(b,u("仅导入流水，跳过 ","Entries only. Skip ")+skipped,false);
    RadioGroup decisions=new RadioGroup(a);
    if(overlaps>0){
      a.pair(b,u("可能重叠","Possible matches"),""+overlaps);
      a.text(b,u("按日期、收支、金额、分类和备注核对","Matched date, type, amount, category and note"),14,a.muted,false);
      String[] choices={u("合并重叠 · 新增 ","Match · add ")+(n-overlaps),u("全部保留 · 新增 ","Keep both · add ")+n};
      for(int i=0;i<choices.length;i++){
        RadioButton option=new RadioButton(a);
        option.setId(android.view.View.generateViewId());
        boolean blocked=(i==0?"match":"keep").equals(s(r,"unavailable"));
        option.setEnabled(!blocked);
        option.setText(choices[i]+(blocked?" · "+s(r,"reason"):""));
        option.setTextSize(16);
        option.setTextColor(blocked?a.muted:a.ink);
        option.setButtonTintList(android.content.res.ColorStateList.valueOf(a.accent));
        option.setMinHeight(a.dp(48));
        decisions.addView(option,new RadioGroup.LayoutParams(-1,-2));
      }
      b.addView(decisions,new LinearLayout.LayoutParams(-1,-2));
    }
    a.btn(b,u("确认导入","Import"),true,()->{
      int pick=decisions.getCheckedRadioButtonId();
      if(overlaps>0 && pick==-1){a.show(u("请选择重叠处理方式","Choose how to handle matches"));return;}
      if(partial!=null && !partial.isChecked()){a.show(u("请确认仅导入收支","Confirm entries only"));return;}
      String choice=overlaps==0?"":pick==decisions.getChildAt(0).getId()?"match":"keep";
      run(r,choice,partial!=null);
    });
  }
}
