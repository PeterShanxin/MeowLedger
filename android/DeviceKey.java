package paw;

import android.content.*;
import android.security.keystore.*;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;
import static java.nio.charset.StandardCharsets.UTF_8;

// Not a screen lock. A running, authorized app can use this non-exportable key.
final class DeviceKey {
  static final String NAME="meow-sync-v1";
  private final SharedPreferences prefs;

  DeviceKey(Context context) { prefs=context.getSharedPreferences(NAME,Context.MODE_PRIVATE); }
  boolean present() { return prefs.contains("sealed"); }

  private KeyStore store() throws Exception {
    KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    return ks;
  }

  void forget() throws Exception {
    boolean cleared=prefs.edit().clear().commit();
    KeyStore ks=store();
    if(ks.containsAlias(NAME)) ks.deleteEntry(NAME);
    if(!cleared || ks.containsAlias(NAME)) throw new java.io.IOException();
  }

  void save(JSONObject data) throws Exception {
    KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");
    g.init(new KeyGenParameterSpec.Builder(NAME,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256).build());
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE,g.generateKey());
    c.updateAAD(NAME.getBytes(UTF_8));
    byte[] iv=c.getIV();
    if(iv.length!=12) throw new java.io.IOException();
    JSONObject fields=new JSONObject();
    for(String key:new String[]{"key","token","endpoint","auto"}) fields.put(key,data.get(key));
    byte[] ct=c.doFinal(fields.toString().getBytes(UTF_8));
    byte[] packet=ByteBuffer.allocate(iv.length+ct.length).put(iv).put(ct).array();
    if(!prefs.edit().putString("sealed",Base64.getEncoder().encodeToString(packet)).commit())
      throw new java.io.IOException();
  }

  JSONObject read() throws Exception {
    byte[] packet=Base64.getDecoder().decode(prefs.getString("sealed",""));
    Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.DECRYPT_MODE,store().getKey(NAME,null),
        new GCMParameterSpec(128,Arrays.copyOf(packet,12)));
    c.updateAAD(NAME.getBytes(UTF_8));
    return new JSONObject(new String(c.doFinal(packet,12,packet.length-12),UTF_8));
  }
}
