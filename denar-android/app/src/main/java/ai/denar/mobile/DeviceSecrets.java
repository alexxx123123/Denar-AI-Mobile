package ai.denar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import org.json.JSONObject;
import java.security.KeyStore;
import java.util.Locale;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-bound AES-GCM wrapping; not a replacement for the sync passphrase or Google's sign-in. */
final class DeviceSecrets {
    private final SharedPreferences prefs;
    private final String alias;
    DeviceSecrets(Context context,String account) throws Exception {
        prefs=context.getSharedPreferences("denar_device_v1",Context.MODE_PRIVATE);
        alias="denar.mobile."+Wire.hex(Wire.hash("SHA-256",Wire.utf8(account.toLowerCase(Locale.ROOT))));
    }
    private SecretKey key(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(alias)) return (SecretKey)store.getKey(alias,null);
        if (!create) throw new IllegalStateException("Device key unavailable");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return generator.generateKey();
    }
    void put(String field,String value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key(true));
        c.updateAAD(Wire.utf8(alias+":"+field));
        String data=new JSONObject().put("iv",Base64.getEncoder().encodeToString(c.getIV()))
                .put("ciphertext",Base64.getEncoder().encodeToString(c.doFinal(Wire.utf8(value)))).toString();
        if (!prefs.edit().putString(alias+":"+field,data).commit()) throw new IllegalStateException("Secure storage unavailable");
    }
    String get(String field) throws Exception {
        String data=prefs.getString(alias+":"+field,null);if(data==null)return null;
        JSONObject e=new JSONObject(data);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.getDecoder().decode(e.getString("iv"))));
        c.updateAAD(Wire.utf8(alias+":"+field));
        return new String(c.doFinal(Base64.getDecoder().decode(e.getString("ciphertext"))),java.nio.charset.StandardCharsets.UTF_8);
    }
    boolean has(String field){return prefs.contains(alias+":"+field);}
    void remove(String field){prefs.edit().remove(alias+":"+field).commit();}
}
