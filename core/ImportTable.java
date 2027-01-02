package paw;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.json.*;

/** Exact dialects only. Unknown headers require a validated, zero-based field map. */
final class ImportTable {
  static final String OLD="类别,分类,金额,时间,账户,备注";
  static final String MONEY="date,account,category,amount,currency,converted amount,currency,description";
  static final String REAL="date,account,category,subcategory,note,amount,income/expense,tag,description";
  static final String CASHEW="account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective";
  static final String[] FIELDS={"day","category","amount","kind","note","account","currency"};
  static final List<String> DATES=Arrays.asList("yyyy-MM-dd","dd/MM/yyyy","MM/dd/yyyy","yyyy/MM/dd");
  static String get(String[] row,int i){return i<0?"":row[i];}
  static String join(String a,String b){return a.isEmpty()?b:b.isEmpty()?a:a+" · "+b;}

  static JSONObject parse(Migration m,List<String[]> rows,boolean binary) throws Exception {
    m.check(rows!=null && rows.size()>1 && rows.size()<=10001,"表格应有标题和 1–10000 笔记录","Expected headers and 1–10,000 entries");
    String[] header=rows.get(0);
    m.check(header.length>=3 && header.length<=40,"列数应为 3–40","Expected 3–40 columns");
    for(String h:header)m.check(h.length()<=100 && h.indexOf(0)<0,"列名无效","Invalid column name");
    String key=String.join(",",header).toLowerCase(Locale.ROOT);
    int[] ix;
    if(key.equals(OLD) && header.length==6) {
      ix=new int[]{3,1,2,0,5,4,-1};m.family="legacy";m.format=binary?"XLS":"CSV";
    } else if(key.equals(MONEY) && header.length==8) {
      ix=new int[]{0,2,3,-1,7,1,4};m.family=m.format="Monefy";
    } else if(key.equals(REAL) && header.length==9) {
      ix=new int[]{0,2,5,6,4,1,-1};m.family=m.format="Realbyte";
    } else if(key.equals(CASHEW) && header.length==15) {
      ix=new int[]{5,8,1,6,4,0,2};m.family=m.format="Cashew";
    } else {
      m.check(!binary,"仅支持已知 XLS 表头，请先转为 CSV","Unrecognized XLS. Save as UTF-8 CSV first.");
      if(!m.p.has("mapping")){
        JSONArray a=new JSONArray();
        for(String h:header)a.put(h);
        return new JSONObject().put("headers",a).put("count",rows.size()-1);
      }
      JSONObject map=m.p.getJSONObject("mapping");
      ix=new int[FIELDS.length];
      Set<Integer> seen=new HashSet<>();
      for(int i=0;i<ix.length;i++) {
        Object v=map.has(FIELDS[i])?map.get(FIELDS[i]):-1;
        m.check(v instanceof Integer,"列编号无效","Invalid column number");
        int n=(Integer)v;
        m.check(n>=-1 && n<header.length && (n>=0?seen.add(n):i>=3),"日期、分类和金额必选，请勿重复选列","Choose distinct date, category and amount columns");
        ix[i]=n;
      }
      Iterator<String> it=map.keys();
      while(it.hasNext())m.check(Arrays.asList(FIELDS).contains(it.next()),"未知字段","Unknown field");
      m.family="mapped";m.format="CSV · "+m.tr("自定义","Custom");
    }
    String pattern=m.p.optString("dateFormat","yyyy-MM-dd");
    m.check(DATES.contains(pattern),"请选择日期格式","Choose date format");
    DateTimeFormatter fmt=DateTimeFormatter.ofPattern(pattern.replace("yyyy","uuuu"),Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    java.util.regex.Pattern amountPattern=java.util.regex.Pattern.compile("[+-]?[0-9]{1,11}(\\.[0-9]{1,2})?");
    String lastDate=null;
    LocalDate lastDay=null;
    Instant midnight=null;
    for(int i=1;i<rows.size();i++){
      m.line=i+1; String[] r=rows.get(i);
      if(r.length==1 && r[0].isEmpty())continue;
      m.check(r.length==header.length,"列数与标题不符","Column count differs from header");
      String date=r[ix[0]].trim(), cat=r[ix[1]], amount=r[ix[2]].trim(), kind=get(r,ix[3]).trim().toLowerCase(Locale.ROOT);
      String note=get(r,ix[4]), account=get(r,ix[5]), code=get(r,ix[6]).trim().toUpperCase(Locale.ROOT);
      m.check(ix[6]<0 || code.equals(m.currency),"币种不一致，请按币种分开导入","Currency mismatch. Import one currency at a time.");
      Instant stamp;
      LocalDate day;
      if("Cashew".equals(m.family)) {
        m.check(("null".equals(r[7])||r[7].isEmpty()) && (kind.equals("true")||kind.equals("false")),
            "仅支持普通收支","Only ordinary expenses and income are supported");
        kind=kind.equals("true")?"income":"expense";
        LocalDateTime dt=LocalDateTime.parse(date.replace(' ','T'));
        stamp=dt.atZone(m.zone).toInstant();day=dt.toLocalDate();
        note=join(r[3],note);cat=join(cat,r[9]);
      } else {
        try {
          if(!date.equals(lastDate)){
            LocalDate parsed=LocalDate.parse(date,fmt);
            lastDate=date;
            lastDay=parsed;
            midnight=parsed.atStartOfDay(m.zone).toInstant();
          }
          day=lastDay;stamp=midnight;
        }
        catch(Exception e){throw new Migration.Problem(m.tr("第 "+m.line+" 行 · 日期无效，请检查格式","Row "+m.line+" · Check date format"));}
      }
      if("Realbyte".equals(m.family)){cat=join(cat,r[3]);note=join(join(note,r[7]),r[8]);}
      if("Monefy".equals(m.family))m.check(!cat.toLowerCase(Locale.ROOT).startsWith("transfer"),"不支持转账","Transfers are unsupported");
      m.check(amountPattern.matcher(amount).matches(),"请检查金额","Check amount");
      boolean negative=amount.startsWith("-");
      if(ix[3]<0)kind=negative?"expense":"income";
      if(kind.equals("收入"))kind="income";
      if(kind.equals("支出"))kind="expense";
      m.check(kind.equals("expense") || (kind.equals("income")&&!negative),"仅支持收支，请检查类型与金额方向","Check income/expense and amount sign");
      String value=new BigDecimal(amount).abs().toPlainString();
      m.add("",account,account,"",cat,kind,value,day,stamp,note);
    }
    return null;
  }
}
