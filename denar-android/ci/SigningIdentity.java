import java.io.File;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Inspect the locally provisioned keystore without exposing key material. */
class SigningIdentity {
    // Public SHA-1 registered for ai.denar.mobile in the Denar AI Google Cloud project.
    private static final String REGISTERED_ANDROID_SHA1="a7af6e85b85edb00efcc8536c469936167e33a67";
    public static void main(String[] args)throws Exception{
        char[] password=System.getenv("STORE_PASSWORD").toCharArray();
        try{
            KeyStore store=KeyStore.getInstance(new File(args[0]),password);
            String selected=null;
            var aliases=store.aliases();
            while(aliases.hasMoreElements()){
                String alias=aliases.nextElement();
                if(!store.isKeyEntry(alias))continue;
                if(selected!=null)throw new IllegalArgumentException("Exactly one signing key is required");
                selected=alias;
            }
            if(selected==null||selected.length()>256||selected.matches("(?s).*\\p{Cntrl}.*"))throw new IllegalArgumentException("Invalid signing alias");
            var cert=store.getCertificate(selected);
            String fingerprint=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(cert.getEncoded()));
            String expected=System.getenv("EXPECTED_SHA1").replace(":","").toLowerCase(java.util.Locale.ROOT);
            if(!fingerprint.equals(expected)||!fingerprint.equals(REGISTERED_ANDROID_SHA1))
                throw new IllegalArgumentException("Signing certificate does not match registered Android OAuth fingerprint");
            // Only non-secret metadata is written into the build environment.
            System.out.println("DENAR_ANDROID_KEY_ALIAS="+selected);
            System.out.println("DENAR_ANDROID_STORE_TYPE="+store.getType());
            System.out.println("DENAR_ANDROID_SIGNING_SHA1="+fingerprint);
        }finally{java.util.Arrays.fill(password,'\0');}
    }
}
