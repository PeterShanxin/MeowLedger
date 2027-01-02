package paw;

import java.io.*;
import java.math.BigDecimal;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.zip.*;
import java.util.regex.Pattern;

/** A single in-memory pass. Member names are never used as paths. */
final class LegacyZip {
  private static final Pattern TIME=Pattern.compile("[0-9]{13}");
  private static final Pattern AMOUNT=Pattern.compile("[0-9]{1,11}(\\.[0-9]{1,2})?");
  private static final Pattern ESCAPE=Pattern.compile("[a-fA-F0-9]{4}");
  private static final Pattern NUMBER=Pattern.compile("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?");
  static final Set<String> NAMES=new HashSet<>(Arrays.asList(
      "source.json","category.json","b.json","fund.json","budget.json","l.json"));
  static void require(boolean ok) { if(!ok) throw new IllegalArgumentException("zip"); }
  static String utf8(byte[] bytes) throws Exception {
    String s=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    return s.startsWith("\ufeff") ? s.substring(1) : s;
  }
  static void read(byte[] input, Migration m) throws Exception {
    int end=input.length-22;
    while(end>=0 && end>=input.length-65557 && LegacyXls.i32(input,end)!=0x06054b50)end--;
    require(end>=0 && end>=input.length-65557 && LegacyXls.u16(input,end+20)==input.length-end-22);
    require(LegacyXls.u16(input,end+10)==6 && LegacyXls.i32(input,end+4)==0);
    int cd=LegacyXls.i32(input,end+16);
    require(cd>0 && cd<end && end-cd==LegacyXls.i32(input,end+12));
    Map<String,Long> crc=new HashMap<>();
    int off=cd;
    for(int i=0;i<6;i++) {
      require(LegacyXls.i32(input,off)==0x02014b50);
      int n=LegacyXls.u16(input,off+28);
      String key=new String(input,off+46,n,StandardCharsets.US_ASCII);
      require(NAMES.contains(key) && crc.put(key,LegacyXls.i32(input,off+16)&0xffffffffL)==null);
      off+=46+n+LegacyXls.u16(input,off+30)+LegacyXls.u16(input,off+32);
    }
    require(off==end);
    Map<String,byte[]> files=new HashMap<>();
    try(ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(input))){
      int total=0; byte[] buf=new byte[8192];
      for(ZipEntry e;(e=in.getNextEntry())!=null;) {
        String name=e.getName();
        require(NAMES.contains(name) && !files.containsKey(name));
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        for(int n;(n=in.read(buf))!=-1;) {
          total+=n;
          require(total<=12*1024*1024 && bytes.size()+n<=("source.json".equals(name)?10000000:1000000));
          bytes.write(buf,0,n);
        }
        require(e.getCrc()==crc.get(name));
        files.put(name,bytes.toByteArray());
      }
    }
    require(files.size()==6);
    for(String f:Arrays.asList("fund","budget","l")) {
      String v=utf8(files.remove(f+".json"));
      if(!v.matches("(?s)\\s*\\[\\s*\\]\\s*")) {
        require(v.trim().startsWith("[") && v.trim().endsWith("]"));
        m.unsupported.add(f);
      }
    }
    Map<String,String> books=new HashMap<>(), cats=new HashMap<>(), kinds=new HashMap<>();
    Json b=new Json(files.remove("b.json"));
    while(b.more()) {
      Map<String,Object> x=b.object();
      require(books.put(text(x,"u"),text(x,"n"))==null && books.size()<=100);
    }
    Json c=new Json(files.remove("category.json"));
    while(c.more()) {
      Map<String,Object> x=c.object();
      String id=text(x,"uuid");
      require(cats.put(id,text(x,"name"))==null && cats.size()<=3000);
      kinds.put(id,kind(x));
    }
    Json src=new Json(files.remove("source.json"));
    Set<String> ids=new HashSet<>();
    while(src.more()) {
      m.line++;
      Map<String,Object> x=src.object();
      String id=text(x,"uuid"),book=text(x,"b"),cat=text(x,"category"),type=kind(x);
      require(ids.add(id) && books.containsKey(book) && type.equals(kinds.get(cat)));
      String raw=number(x,"recordTime");
      require(TIME.matcher(raw).matches());
      Instant instant=Instant.ofEpochMilli(Long.parseLong(raw));
      LocalDate date=instant.atZone(m.zone).toLocalDate();
      String note=x.get("remark")==null?"":string(x.get("remark"));
      boolean missing=x.get("images")!=null && !string(x.get("images")).trim().isEmpty();
      if(missing)m.missing++;
      String amount=number(x,"amount");
      require(AMOUNT.matcher(amount).matches());
      m.add(id,book,books.get(book),cat,cats.get(cat),type,amount,date,instant,note);
    }
  }
  static String kind(Map<String,Object> x) {
    if(x.get("type")==null)return "expense";
    require("1".equals(number(x,"type")));
    return "income";
  }
  static String number(Map<String,Object> x,String k) {
    require(x.get(k) instanceof BigDecimal);
    return x.get(k).toString();
  }
  static String string(Object o) { require(o instanceof String); return (String)o; }
  static String text(Map<String,Object> x,String k) {
    String s=string(x.get(k));
    require(!s.trim().isEmpty() && s.length()<=160 && s.indexOf(0)<0);
    return s;
  }

  // The Android JSON implementation converts fractions to doubles. Parse bounded
  // flat objects here so both runtimes validate the same decimal tokens.
  static final class Json {
    final String s;
    int p, count;
    Json(byte[] b) throws Exception {s=utf8(b); take('[');}
    char peek() {
      while(p<s.length() && " \t\r\n".indexOf(s.charAt(p))>=0)p++;
      return p<s.length()?s.charAt(p):0;
    }
    void take(char c) { require(peek()==c); p++; }
    boolean more() {
      if(peek()==']'){p++;peek();require(p==s.length());return false;}
      if(count++>0) take(',');
      require(count<=10000);
      return true;
    }
    String quoted() {
      take('"');
      StringBuilder v=new StringBuilder();
      while(s.charAt(p)!='"') {
        char c=s.charAt(p++);
        require(c>=32 && v.length()<8192);
        if(c=='\\') {
          char e=s.charAt(p++);
          if(e=='u') {
            String hex=s.substring(p,p+4);
            require(ESCAPE.matcher(hex).matches());
            c=(char)Integer.parseInt(hex,16);p+=4;
          } else {
            int i="\"\\/bfnrt".indexOf(e);require(i>=0);
            c="\"\\/\b\f\n\r\t".charAt(i);
          }
        }
        v.append(c);
      }
      p++;
      String r=v.toString();
      for(int i=0;i<r.length();i++) if(Character.isSurrogate(r.charAt(i)))
        require(Character.isSurrogatePair(r.charAt(i),r.charAt(++i)));
      return r;
    }
    Object value(int depth) {
      require(depth<=6);
      char c=peek();
      if(c=='"') return quoted();
      if(c=='['||c=='{') {
        p++;char end=c=='['?']':'}';
        for(int i=0;peek()!=end;i++) {
          require(i<128);
          if(i>0)take(',');
          if(c=='{'){quoted();take(':');}
          value(depth+1);
        }
        p++;return Boolean.TRUE;
      }
      int a=p;
      while(p<s.length() && ",}] \r\n\t".indexOf(s.charAt(p))<0)p++;
      require(p>a && p-a<=32);
      String t=s.substring(a,p);
      if(t.equals("null"))return null;
      if(t.equals("true")||t.equals("false"))return Boolean.valueOf(t);
      // Epoch stamps, ordering and type fields are normally unsigned integer tokens.
      boolean integer=t.length()==1 || t.charAt(0)!='0';
      for(int i=0;integer && i<t.length();i++) integer=t.charAt(i)>='0' && t.charAt(i)<='9';
      require(integer || NUMBER.matcher(t).matches());
      return new BigDecimal(t);
    }
    Map<String,Object> object() {
      take('{');Map<String,Object> x=new HashMap<>();
      while(peek()!='}') {
        if(!x.isEmpty())take(',');
        String k=quoted();take(':');
        require(k.length()<=80 && x.size()<64 && !x.containsKey(k));
        x.put(k,value(1));
      }
      p++;return x;
    }
  }
}
