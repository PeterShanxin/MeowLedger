package paw;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

// Session only. No credential or recovery key in the journal, URL or preferences.
final class Relay {
  final String endpoint, vault;
  private final SecretKeySpec key;
  private final String token;
  private final SecureRandom random = new SecureRandom();

  static class Refused extends IOException {
    final int code;
    Refused(int code) { this.code = code; }
  }

  static String hash(String value) throws Exception {
    byte[] data = MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF_8));
    StringBuilder s = new StringBuilder();
    for (byte b : data) s.append(Integer.toHexString((b & 255) + 256).substring(1));
    return s.toString();
  }

  Relay(String endpoint, String recovery, String token) throws Exception {
    if (!endpoint.matches("https://[a-zA-Z0-9.-]{1,253}") &&
        !endpoint.equals("http://127.0.0.1:8787")) throw new Refused(400);
    if (!recovery.matches("[0-9a-f]{64}") || !token.matches("[0-9a-f]{64}") ||
        recovery.equals(token)) throw new Refused(400);
    byte[] bytes = new byte[32];
    for (int i=0;i<32;i++) bytes[i]=(byte)Integer.parseInt(recovery.substring(2*i,2*i+2),16);
    key = new SecretKeySpec(bytes, "AES");
    Arrays.fill(bytes,(byte)0);
    this.token = token;
    this.endpoint = endpoint;
    vault = hash(recovery);
  }

  private Cipher cipher(int mode, byte[] nonce, long seq, String prev) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(mode,key,new GCMParameterSpec(128,nonce));
    c.updateAAD(("MeowLedger/1/"+vault+"/"+seq+"/"+prev).getBytes(UTF_8));
    return c;
  }

  String seal(String[] row, long seq, String prev) throws Exception {
    byte[] nonce = new byte[12];
    random.nextBytes(nonce);
    byte[] ct = cipher(Cipher.ENCRYPT_MODE,nonce,seq,prev)
        .doFinal(Ledger.obj(row).toString().getBytes(UTF_8));
    byte[] data = Arrays.copyOf(nonce,12+ct.length);
    System.arraycopy(ct,0,data,12,ct.length);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
  }

  String[] open(String body,long seq,String prev) throws Exception {
    byte[] data = Base64.getUrlDecoder().decode(body);
    if (data.length < 28 || !Base64.getUrlEncoder().withoutPadding().encodeToString(data).equals(body))
      throw new GeneralSecurityException();
    byte[] clear = cipher(Cipher.DECRYPT_MODE,Arrays.copyOf(data,12),seq,prev)
        .doFinal(data,12,data.length-12);
    return Ledger.row(new JSONObject(new String(clear,UTF_8)));
  }

  JSONObject step(String op,long n,String prev,String body) throws Exception {
    byte[] bytes = new JSONObject().put("op",op).put("n",n).put("prev",prev)
        .put("v",vault).put("body",body).toString().getBytes(UTF_8);
    if (bytes.length > 1950000) throw new Refused(413);
    HttpURLConnection c = (HttpURLConnection)URI.create(endpoint+"/v1").toURL().openConnection();
    try {
      c.setInstanceFollowRedirects(false);
      c.setUseCaches(false);
      c.setConnectTimeout(5000);
      c.setReadTimeout(12000);
      c.setRequestMethod("POST");
      c.setRequestProperty("Content-Type","application/json");
      c.setRequestProperty("Authorization","Bearer "+token);
      c.setDoOutput(true);
      c.setFixedLengthStreamingMode(bytes.length);
      try(OutputStream out=c.getOutputStream()) { out.write(bytes); }
      int code=c.getResponseCode();
      if (code!=200) throw new Refused(code);
      try(InputStream in=c.getInputStream()) {
        byte[] buffer=new byte[8192];
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        int len;
        while ((len=in.read(buffer))!=-1) {
          if(out.size()+len>1950000) throw new Refused(413);
          out.write(buffer,0,len);
        }
        return new JSONObject(new String(out.toByteArray(),UTF_8));
      }
    } finally { c.disconnect(); }
  }
}
