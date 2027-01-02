package paw;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Read only one BIFF8 values sheet. No formula evaluator, embedded objects or external links. */
final class LegacyXls {
  static final int END = -2;
  final byte[] data;
  final int sector;
  final int[] fat;
  final BitSet used = new BitSet();
  static void require(boolean ok) {
    if (!ok) throw new IllegalArgumentException("xls");
  }
  static int u16(byte[] a, int i) {
    return (a[i]&255) | (a[i+1]&255)<<8;
  }
  static int i32(byte[] a, int i) {
    return u16(a,i) | u16(a,i+2)<<16;
  }
  int block(int index) {
    require(index >= 0 && index < fat.length && !used.get(index));
    used.set(index);
    return (index+1)*sector;
  }
  LegacyXls(byte[] bytes) {
    data = bytes;
    require(u16(data,28)==65534 && (u16(data,30)==9 || u16(data,30)==12));
    sector = 1<<u16(data,30);
    require(data.length%sector==0 && i32(data,56)==4096 && i32(data,72)==0);
    fat = new int[data.length/sector-1];
    int count = i32(data,44);
    require(count>0 && count<=109 && count*(sector/4)>=fat.length);
    int n=0;
    for(int i=0;i<count;i++) {
      int start=block(i32(data,76+i*4));
      for(int j=0;j<sector && n<fat.length;j+=4) fat[n++]=i32(data,start+j);
    }
  }
  byte[] stream(int index, int max, int size) throws Exception {
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    while(index!=END) {
      int pos=block(index);
      require(out.size()+sector<=max);
      out.write(data,pos,sector);
      index=fat[index];
    }
    if(size<0) return out.toByteArray();
    require(size<=out.size() && size>out.size()-sector);
    return Arrays.copyOf(out.toByteArray(),size);
  }
  byte[] workbook() throws Exception {
    byte[] dir=stream(i32(data,48),262144,-1);
    int start=-1,size=0,root=-1,rootSize=0;
    for(int i=0;i<dir.length;i+=128) {
      int type=dir[i+66];
      if(type==0) continue;
      int n=u16(dir,i+64);
      require(n>=2 && n<=64 && n%2==0);
      String name=new String(dir,i,n-2,StandardCharsets.UTF_16LE);
      if(type==5) { root=i32(dir,i+116); rootSize=i32(dir,i+120); }
      if(type==2 && ("Workbook".equalsIgnoreCase(name)||"Book".equalsIgnoreCase(name))) {
        require(start==-1 && i32(dir,i+124)==0);
        start=i32(dir,i+116); size=i32(dir,i+120);
      }
    }
    require(start>=0 && size>0 && size<=data.length);
    if(size>=4096) return stream(start,data.length,size);
    require(u16(data,32)==6 && rootSize>0 && rootSize<=data.length);
    byte[] mini=stream(root,data.length,rootSize), links=stream(i32(data,60),data.length,-1);
    byte[] out=new byte[size];
    BitSet seen=new BitSet();
    for(int p=0;p<size;p+=64) {
      require(start>=0 && start<mini.length/64 && !seen.get(start));
      seen.set(start);
      System.arraycopy(mini,start*64,out,p,Math.min(64,size-p));
      start=i32(links,start*4);
    }
    require(start==END);
    return out;
  }

  // CONTINUE starts with a character-width byte only in the character array.
  static final class Strings {
    final List<ByteBuffer> chunks=new ArrayList<>();
    int index;
    ByteBuffer part() { return chunks.get(index); }
    int octet() {
      if(!part().hasRemaining()) index++;
      return part().get()&255;
    }
    int word(){ return octet()|(octet()<<8); }
    int integer(){ return word()|(word()<<16); }
    String next() {
      int n=word(), flags=octet();
      require(n<=4096 && (flags&~13)==0);
      int rich=(flags&8)!=0 ? word()*4 : 0, extra=(flags&4)!=0 ? integer() : 0;
      require(extra>=0 && extra<=65536 && rich<=65536);
      boolean wide=(flags&1)!=0;
      StringBuilder s=new StringBuilder();
      for(int k=0;k<n;k++) {
        if(!part().hasRemaining()) {
          index++;
          int mode=octet();
          require(mode<=1);
          wide=mode==1;
        }
        require(!wide || part().remaining()>=2);
        s.append((char)(wide?word():octet()));
      }
      for(int i=0;i<rich+extra;i++) octet();
      return s.toString();
    }
  }
  static double rk(int v) {
    double value=(v&2)!=0 ? v>>2 : Double.longBitsToDouble(((long)v&~3L)<<32);
    return (v&1)!=0?value/100:value;
  }
  static String decimal(double d) {
    require(Double.isFinite(d));
    return java.math.BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
  }
  final TreeMap<Integer,String[]> rows=new TreeMap<>();
  int width, chars;
  void cell(int r,int c,String value) {
    require(r<=10000 && c<40 && (chars+=value.length())<=3000000);
    String[] line=rows.get(r);
    if(line==null) rows.put(r,line=new String[40]);
    require(line[c]==null);
    line[c]=value;
    width=Math.max(width,c+1);
  }
  List<String[]> read() throws Exception {
    byte[] bytes=workbook();
    ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    List<String> pool=new ArrayList<>();
    int sheet=-1, tabs=0;
    boolean inside=false, done=false;
    require(u16(bytes,0)==0x809 && u16(bytes,4)==0x600 && u16(bytes,6)==5);
    while(b.remaining()>=4) {
      int pos=b.position(),type=b.getShort()&65535, len=b.getShort()&65535;
      require(len<=8224 && len<=b.remaining());
      int p=b.position();
      b.position(p+len);
      if(type==0x2f || type==6 || type==0x205 || type==0x4bc) throw new IllegalArgumentException("xls");
      if(type==0x85) {
        require(++tabs==1 && len>=8 && bytes[p+5]==0);
        sheet=i32(bytes,p);
      } else if(type==0xfc) {
        require(!inside && pool.isEmpty() && len>=8);
        Strings s=new Strings();
        s.chunks.add(ByteBuffer.wrap(bytes,p+8,len-8));
        while(b.remaining()>=4 && u16(bytes,b.position())==0x3c) {
          b.getShort();
          int n=b.getShort()&65535;
          require(n>0 && n<=8224 && s.chunks.size()<4096);
          s.chunks.add(ByteBuffer.wrap(bytes,b.position(),n));
          b.position(b.position()+n);
        }
        int count=i32(bytes,p+4);
        require(count>=0 && count<=100000);
        for(int i=0;i<count;i++) pool.add(s.next());
      } else if(type==0x809 && pos!=0) {
        require(pos==sheet && len>=4 && u16(bytes,p+2)==16);
        inside=true;
      } else if(type==10 && inside) {
        done=true;
        break;
      } else if(inside && (type==0xfd || type==0x203 || type==0x27e || type==0xbd || type==0x204)) {
        require(len>=8);
        int row=u16(bytes,p), col=u16(bytes,p+2);
        if(type==0xbd) {
          require(len>=12 && (len-6)%6==0 && u16(bytes,p+len-2)==col+(len-6)/6-1);
          for(int j=6;j<len-2;j+=6) cell(row,col++,decimal(rk(i32(bytes,p+j))));
        } else if(type==0x204) {
          Strings s=new Strings();
          s.chunks.add(ByteBuffer.wrap(bytes,p+6,len-6));
          cell(row,col,s.next());
        } else {
          require(len==(type==0x203?14:10));
          cell(row,col,type==0xfd ? pool.get(i32(bytes,p+6)) :
              decimal(type==0x203 ? b.getDouble(p+6) : rk(i32(bytes,p+6))));
        }
      }
    }
    require(done && tabs==1 && !rows.isEmpty() && rows.firstKey()==0);
    List<String[]> result=new ArrayList<>();
    for(String[] line:rows.values()) {
      String[] a=Arrays.copyOf(line,width);
      for(int i=0;i<width;i++) if(a[i]==null)a[i]="";
      result.add(a);
    }
    return result;
  }
}
