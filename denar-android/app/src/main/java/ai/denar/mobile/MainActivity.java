package ai.denar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AtomicFile;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int AUTH=41;
    private static final int BG=Color.rgb(13,20,24), SURFACE=Color.rgb(24,34,38), MUTED=Color.rgb(147,168,174),
            FG=Color.rgb(232,242,239), TEAL=Color.rgb(81,212,196), BLUE=Color.rgb(29,72,77);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LinearLayout root, rows;
    private TextView status;
    private EditText passphrase, composer;
    private CheckBox remember;
    private byte[] key;
    private String email, token, project, screen="welcome", query="", expectedAccount;
    private Api.Config provider;
    private Catalog catalog;
    private boolean busy, history, allowWrite;
    private int generation, limit=50;
    private JSONObject active;
    private long activeCreated;
    private String activeProject, activeUsage="";
    private final Runnable autoRefresh=new Runnable(){
        @Override public void run(){
            if (!busy && key!=null && token!=null && screen.equals("list")) refresh(false);
            handler.postDelayed(this,120000);
        }
    };
    private final Outbox.Disk disk=new Outbox.Disk(){
        public void write(File file,byte[] bytes)throws Exception{MainActivity.write(file,bytes);}
        public byte[] read(File file,int max)throws Exception{return MainActivity.read(file,max);}
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        email=getPreferences(MODE_PRIVATE).getString("cached_account",null);
        showWelcome();
        if(email!=null){
            try { if(new DeviceSecrets(this,email).has("sync-key")) connect(true); }
            catch(Exception ignored){}
        }
    }
    @Override protected void onResume(){super.onResume(); handler.removeCallbacks(autoRefresh);handler.postDelayed(autoRefresh,120000);}
    @Override protected void onPause(){super.onPause();handler.removeCallbacks(autoRefresh);}
    @Override protected void onDestroy(){generation++;handler.removeCallbacks(autoRefresh);wipe();worker.shutdownNow();super.onDestroy();}
    private void wipe(){if(key!=null)Arrays.fill(key,(byte)0);key=null;provider=null;active=null;catalog=null;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void base(String name,String title,boolean scroll){
        screen=name;
        LinearLayout outer=vertical();outer.setBackgroundColor(BG);
        outer.setOnApplyWindowInsetsListener((v,insets)->{
            outer.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        root=vertical();root.setPadding(dp(16),dp(14),dp(16),dp(12));
        if(scroll){ScrollView s=new ScrollView(this);s.setFillViewport(true);s.addView(root);outer.addView(s,new LinearLayout.LayoutParams(-1,-1));}
        else outer.addView(root,new LinearLayout.LayoutParams(-1,-1));
        setContentView(outer);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.denar_icon);header.addView(icon,new LinearLayout.LayoutParams(dp(32),dp(32)));
        TextView heading=new TextView(this);heading.setText(title);heading.setTextSize(23);heading.setTextColor(FG);heading.setTypeface(null,Typeface.BOLD);heading.setPadding(dp(10),0,0,0);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        status=text(root,"",13,MUTED);
    }
    private TextView text(LinearLayout target,String value,int size,int color){
        TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);
        view.setPadding(0,dp(6),0,dp(6));target.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private Button makeButton(String label,Runnable action,boolean primary){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(primary?BG:FG);
        b.setBackground(rounded(primary?TEAL:SURFACE,12));b.setBackgroundTintList(null);
        b.setMinHeight(dp(44));b.setPadding(dp(12),dp(8),dp(12),dp(8));
        b.setOnClickListener(v->{if(!busy)action.run();});return b;
    }
    private Button button(LinearLayout target,String label,Runnable action,boolean primary){
        Button b=makeButton(label,action,primary);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);target.addView(b,lp);return b;
    }
    private LinearLayout horizontal(LinearLayout target){LinearLayout h=new LinearLayout(this);h.setGravity(Gravity.CENTER_VERTICAL);target.addView(h,new LinearLayout.LayoutParams(-1,-2));return h;}
    private void half(LinearLayout row,String label,Runnable action,boolean primary){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),dp(4),dp(3),dp(6));row.addView(makeButton(label,action,primary),lp);
    }
    private EditText field(LinearLayout target,String hint,String value,boolean secret){
        EditText e=new EditText(this);e.setHint(hint);e.setHintTextColor(MUTED);e.setTextColor(FG);e.setTextSize(16);
        e.setInputType(InputType.TYPE_CLASS_TEXT|(secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:0));e.setSaveEnabled(false);e.setSingleLine(true);
        e.setBackground(rounded(SURFACE,10));e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setText(value);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);target.addView(e,lp);return e;
    }
    private CheckBox check(LinearLayout target,String label,boolean value){
        CheckBox c=new CheckBox(this);c.setText(label);c.setTextColor(FG);c.setButtonTintList(ColorStateList.valueOf(TEAL));c.setChecked(value);target.addView(c);return c;
    }
    private Spinner spinner(LinearLayout target,String[] options,String value){
        Spinner sp=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options);sp.setAdapter(adapter);
        int n=Arrays.asList(options).indexOf(value);sp.setSelection(Math.max(0,n));target.addView(sp,new LinearLayout.LayoutParams(-1,dp(52)));return sp;
    }
    private void link(String url){startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
    private void setBusy(boolean value,String message){busy=value;status.setText(message);if(screen.equals("chat")&&composer!=null)composer.setEnabled(!value);}
    private void failed(String message){setBusy(false,message);}
    private void failure(int request,String message){runOnUiThread(()->{if(valid(request))failed(message);});}
    private boolean valid(int request){return request==generation&&!isDestroyed();}
    private void lock(){generation++;wipe();project=null;history=false;busy=false;showWelcome();}
    private void showWelcome(){
        base("welcome","Denar AI",true);
        text(root,"Your AI workspace, wherever you are.",18,FG);
        if(email!=null)text(root,email+(token==null?" · device account":" · Google connected"),14,MUTED);
        button(root,token==null?"Continue with Google":"Reconnect Google",()->connect(false),true);
        if(email!=null){
            passphrase=field(root,"Existing sync passphrase","",true);
            try {remember=check(root,"Remember unlock on this device",new DeviceSecrets(this,email).has("sync-key"));}
            catch(Exception e){remember=check(root,"Remember unlock on this device",false);}
            button(root,token==null?"Unlock offline":"Unlock and sync",this::unlock,false);
            button(root,"Disconnect this device",()->{
                new AlertDialog.Builder(this).setTitle("Disconnect?").setMessage("The saved unlock key and API credentials will be removed from this phone. Encrypted conversations and pending work are kept.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,w)->{
                        try{DeviceSecrets secrets=new DeviceSecrets(this,email);secrets.remove("sync-key");secrets.remove("provider");}catch(Exception ignored){}
                        token=null;email=null;getPreferences(MODE_PRIVATE).edit().remove("cached_account").apply();lock();
                    }).show();
            },false);
        }
        button(root,"Download updates",()->link("https://github.com/alexxx123123/Denar-AI-Mobile/releases"),false);
        button(root,"Source and licence",()->link("https://github.com/alexxx123123/Denar-AI-Mobile/tree/denar-dev/denar-android"),false);
        text(root,"Encrypted sync · Android preview",13,MUTED);
    }
    private void connect(boolean auto){
        expectedAccount=auto?email:null;
        setBusy(true,"Connecting to Google…");
        AuthorizationRequest.Builder builder=AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(Drive.SCOPE)));
        if(auto&&email!=null)builder.setAccount(new android.accounts.Account(email,"com.google"));
        Identity.getAuthorizationClient(this).authorize(builder.build())
            .addOnSuccessListener(result->{
                if(isDestroyed())return;
                if(result.hasResolution()){
                    try{startIntentSenderForResult(result.getPendingIntent().getIntentSender(),AUTH,null,0,0,0);}
                    catch(Exception e){failed("Could not open account selection.");}
                }else authorized(result);
            }).addOnFailureListener(e->failed("Google authorization unavailable. You can unlock cached conversations."));
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=AUTH)return;
        if(result!=RESULT_OK||data==null){failed("Google sign-in cancelled.");return;}
        try{authorized(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data));}
        catch(Exception e){failed("Google authorization failed.");}
    }
    private void authorized(AuthorizationResult result){
        String access=result.getAccessToken();
        if(access==null||!result.getGrantedScopes().contains(Drive.SCOPE)){failed("Google Drive permission was not granted.");return;}
        int request=generation;
        worker.execute(()->{
            try{
                String account=new Drive(access).email();
                if(!account.contains("@")||(expectedAccount!=null&&!expectedAccount.equalsIgnoreCase(account)))throw new IllegalStateException("Account mismatch");
                runOnUiThread(()->{
                    if(!valid(request))return;
                    wipe();project=null;email=account;token=access;busy=false;
                    getPreferences(MODE_PRIVATE).edit().putString("cached_account",account).apply();
                    showWelcome();
                    try{
                        String stored=new DeviceSecrets(this,account).get("sync-key");
                        if(stored!=null){beginUnlock(null,true);return;}
                    }catch(Exception ignored){}
                    status.setText("Google connected. Enter your existing sync passphrase.");
                });
            }catch(Exception e){failure(request,"Could not verify the Google account.");}
        });
    }
    private File folder(String account)throws Exception{
        File dir=new File(getNoBackupFilesDir(),"sync-"+Wire.hex(Wire.hash("SHA-256",Wire.utf8(account.toLowerCase(Locale.ROOT)))));
        if(!dir.exists()&&!dir.mkdirs())throw new IllegalStateException("Cache unavailable");return dir;
    }
    private static void write(File file,byte[] bytes)throws Exception{
        AtomicFile atomic=new AtomicFile(file);FileOutputStream out=atomic.startWrite();
        try{out.write(bytes);atomic.finishWrite(out);}catch(Exception e){atomic.failWrite(out);throw e;}
    }
    private static byte[] read(File file,int max)throws Exception{
        if(!file.exists()||file.length()>max)throw new IllegalStateException("No cached data");
        byte[] data=new AtomicFile(file).readFully();if(data.length>max)throw new IllegalStateException("Cache too large");return data;
    }
    private Outbox outbox(String account)throws Exception{return new Outbox(folder(account),disk);}
    private boolean writesEnabled(String account)throws Exception{
        return getPreferences(MODE_PRIVATE).getBoolean("write-"+Wire.hex(Wire.hash("SHA-256",Wire.utf8(account.toLowerCase(Locale.ROOT)))),false);
    }
    private void writeEnabled(boolean enabled)throws Exception{
        getPreferences(MODE_PRIVATE).edit().putBoolean("write-"+Wire.hex(Wire.hash("SHA-256",Wire.utf8(email.toLowerCase(Locale.ROOT)))),enabled).commit();
        allowWrite=enabled;
    }
    private void consent(Runnable action){
        if(allowWrite){action.run();return;}
        new AlertDialog.Builder(this).setTitle("Enable encrypted two-way sync?").setMessage("New mobile chats and projects will be saved locally and uploaded to your Google Drive using your existing encryption key. Conflicting versions are retained. No cloud data is deleted.")
            .setNegativeButton("Cancel",null).setPositiveButton("Enable sync",(d,w)->{try{writeEnabled(true);action.run();}catch(Exception e){failed("Could not enable sync.");}}).show();
    }
    private void unlock(){
        String pass=passphrase.getText().toString();passphrase.setText("");
        if(pass.isEmpty()){beginUnlock(null,remember.isChecked());return;}
        if(pass.length()<12||pass.length()>256){status.setText("Use your original 12–256 character sync passphrase.");return;}
        beginUnlock(pass,remember.isChecked());
    }
    private void beginUnlock(String pass,boolean save){
        final String account=email,access=token;int request=generation;
        setBusy(true,"Unlocking encrypted conversations…");
        worker.execute(()->{
            byte[] derived=null;
            try{
                DeviceSecrets secrets=new DeviceSecrets(this,account);
                derived=pass==null?Wire.unhex(secrets.get("sync-key")):Wire.derive(account,pass);
                if(derived.length!=32)throw new IllegalStateException("Bad key");
                boolean write=writesEnabled(account);
                Catalog loaded;
                String notice=access==null?"Offline cache":"Verified cloud catalogue";
                try{loaded=load(account,access,derived,write);}
                catch(Exception online){if(access==null)throw online;loaded=load(account,null,derived,false);notice="Offline cache · reconnect to synchronize";}
                if(save)secrets.put("sync-key",Wire.hex(derived));else secrets.remove("sync-key");
                Api.Config config=null;
                try{String raw=secrets.get("provider");if(raw!=null)config=Api.Config.from(new JSONObject(raw));}catch(Exception ignored){}
                byte[] verified=derived;derived=null;Catalog result=loaded;Api.Config cfg=config;String label=notice;
                runOnUiThread(()->{if(!valid(request)){Arrays.fill(verified,(byte)0);return;}
                    key=verified;catalog=result;provider=cfg;allowWrite=write;busy=false;showList(label);
                });
            }catch(Exception e){failure(request,"Unable to unlock. Check your passphrase and Google connection.");}
            finally{if(derived!=null)Arrays.fill(derived,(byte)0);}
        });
    }
    private Catalog load(String account,String access,byte[] secret,boolean writeEnabled)throws Exception{
        File index=new File(folder(account),"catalog.json");Outbox pending=outbox(account);
        JSONArray chats,meta;
        if(access!=null){
            Drive drive=new Drive(access);if(!account.equalsIgnoreCase(drive.email()))throw new IllegalStateException("Account mismatch");
            chats=drive.files(Wire.CHAT);meta=drive.files(Wire.META);
            Catalog.read(secret,chats,meta);
            java.util.List<Outbox.Pending> uploaded=writeEnabled?pending.flush(secret,drive,chats,meta):java.util.Collections.emptyList();
            Catalog.read(secret,chats,meta);
            byte[] encoded=Wire.utf8(new JSONObject().put("chats",chats).put("meta",meta).toString());
            if(encoded.length<=40*1024*1024){write(index,encoded);pending.retire(uploaded);}
        }else{
            if(index.exists()){
                JSONObject cached=new JSONObject(new String(read(index,40*1024*1024),StandardCharsets.UTF_8));
                chats=cached.getJSONArray("chats");meta=cached.getJSONArray("meta");
            }else{chats=new JSONArray();meta=new JSONArray();if(pending.list(secret).isEmpty())throw new IllegalStateException("No cached data");}
        }
        pending.overlay(secret,chats,meta);return Catalog.read(secret,chats,meta);
    }
    private void refresh(boolean manual){
        if(token==null){if(manual)connect(false);return;}
        byte[] secret=key.clone();String account=email,access=token;int request=generation;boolean write=allowWrite;
        setBusy(true,"Synchronizing encrypted records…");
        worker.execute(()->{
            try{
                Catalog next=load(account,access,secret,write);int count=outbox(account).list(secret).size();
                runOnUiThread(()->{if(valid(request)){catalog=next;busy=false;showList(count==0?"Up to date":count+" pending records");}});
            }catch(Exception e){failure(request,"Sync unavailable. Local work is retained. Reconnect Google in Settings.");}
            finally{Arrays.fill(secret,(byte)0);}
        });
    }
    private void showList(String hint){
        base("list","Denar AI",false);status.setText(hint);
        LinearLayout actions=horizontal(root);half(actions,"+ New chat",this::newChat,true);half(actions,"Sync",()->refresh(true),false);half(actions,"Settings",this::showSettings,false);
        String label=project==null?"All chats":catalog.projects.getOrDefault(project,"Project");
        LinearLayout tools=horizontal(root);half(tools,"Projects · "+label,this::projects,false);half(tools,history?"Latest only":"Version history",()->{history=!history;limit=50;showList(hint);},false);
        EditText search=field(root,"Search conversations",query,false);
        ScrollView scroll=new ScrollView(this);rows=vertical();scroll.addView(rows);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){} public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();limit=50;renderRows();}public void afterTextChanged(Editable e){}});
        renderRows();
    }
    private void renderRows(){
        rows.removeAllViews();List<Catalog.Entry> entries=new ArrayList<>();
        for(Catalog.Entry e:catalog.recent(history,project))if(e.title.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT)))entries.add(e);
        text(rows,entries.size()+(history?" versions":" conversations"),13,MUTED);
        for(int i=0;i<Math.min(limit,entries.size());i++){
            Catalog.Entry e=entries.get(i);
            LinearLayout card=vertical();card.setBackground(rounded(SURFACE,12));card.setPadding(dp(14),dp(10),dp(14),dp(10));
            TextView name=text(card,e.title,16,FG);name.setTypeface(null,Typeface.BOLD);name.setMaxLines(2);
            String date=DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(new Date(e.time));
            text(card,(e.file.optBoolean("local")?"Pending sync · ":"")+(e.approximate?"Synced ":"")+date+(history?" · "+e.name.substring(e.name.length()-13,e.name.length()-5):""),12,MUTED);
            card.setOnClickListener(v->{if(!busy)open(e);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(8);rows.addView(card,lp);
        }
        if(entries.size()>limit)button(rows,"Show more",()->{limit+=50;renderRows();},false);
        if(entries.isEmpty())text(rows,"No conversations here. Start a new chat or synchronize your other devices.",15,MUTED);
    }
    private void projects(){
        List<String> ids=new ArrayList<>(),names=new ArrayList<>();ids.add(null);names.add("All chats");
        catalog.projects.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e->{ids.add(e.getKey());names.add(e.getValue());});
        new AlertDialog.Builder(this).setTitle("Projects").setItems(names.toArray(new String[0]),(d,n)->{project=ids.get(n);query="";limit=50;showList("Projects");})
            .setPositiveButton("New project",(d,w)->consent(this::newProject)).setNegativeButton("Close",null).show();
    }
    private void newProject(){
        EditText name=new EditText(this);name.setSingleLine(true);name.setHint("Project name");name.setSaveEnabled(false);
        new AlertDialog.Builder(this).setTitle("Create project").setView(name).setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->{
            String value=name.getText().toString().trim();if(value.isEmpty()||value.length()>64){failed("Project name must be 1–64 characters.");return;}
            String id=UUID.randomUUID().toString();byte[] secret=key.clone();String account=email;int request=generation;
            setBusy(true,"Saving project…");worker.execute(()->{
                try{
                    Wire.Record record=Wire.sealMeta(secret,new JSONObject().put("kind","project").put("id",id).put("name",value));
                    outbox(account).add(record,System.currentTimeMillis());
                    Catalog next=load(account,null,secret,false);
                    runOnUiThread(()->{if(valid(request)){catalog=next;project=id;busy=false;showList("Project saved");if(token!=null)refresh(false);}});
                }catch(Exception e){failure(request,"Could not save project.");}finally{Arrays.fill(secret,(byte)0);}
            });
        }).show();
    }
    private void newChat(){active=null;activeCreated=System.currentTimeMillis();activeProject=project;activeUsage="";showChat("New conversation","",null);}
    private void open(Catalog.Entry entry){
        setBusy(true,"Verifying conversation…");byte[] secret=key.clone();String account=email,access=token;int request=generation;
        worker.execute(()->{
            try{
                String body;
                if(entry.file.optBoolean("local"))body=outbox(account).localBody(entry.name,secret);
                else{
                    File cache=new File(folder(account),entry.name);byte[] raw=null;
                    if(cache.exists()){try{raw=read(cache,Wire.CHAT_LIMIT);Wire.verifyBody(entry.file,raw,Wire.CHAT_LIMIT);}catch(Exception e){raw=null;}}
                    if(raw==null){if(access==null)throw new IllegalStateException("Not cached");raw=new Drive(access).download(entry.file);}
                    body=new String(raw,StandardCharsets.UTF_8);
                    Wire.chat(secret,entry.name,body,entry.file.getString("description"));
                    outbox(account).cache(cache,raw);
                }
                JSONObject verified=Wire.chat(secret,entry.name,body,entry.file.getString("description"));
                runOnUiThread(()->{if(valid(request)){active=verified;activeProject=entry.project;activeCreated=entry.created;activeUsage="";busy=false;showChat(entry.title,"",null);}});
            }catch(Exception e){failure(request,"Conversation unavailable or could not be verified. Reconnect Google.");}finally{Arrays.fill(secret,(byte)0);}
        });
    }
    private void showChat(String title,String hint,String draft){
        base("chat","Denar AI",false);status.setText(hint.isEmpty()?(provider==null?"Connect an API provider":provider.model+" · "+provider.effort):hint);
        LinearLayout h=horizontal(root);half(h,"Chats",()->{showList("Conversations");if(token!=null)refresh(false);},false);half(h,"Provider",this::showProvider,false);
        TextView titleView=text(root,title,17,FG);titleView.setTypeface(null,Typeface.BOLD);
        ScrollView scroll=new ScrollView(this);LinearLayout messages=vertical();scroll.addView(messages);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(active==null)text(messages,"What can I help you with?",22,FG);
        else{
            JSONArray array=active.optJSONArray("messages");
            for(int i=0;i<array.length();i++){
                JSONObject item=array.optJSONObject(i);if(item==null)continue;boolean user="user".equals(item.optString("role"));
                LinearLayout bubble=vertical();bubble.setBackground(rounded(user?BLUE:SURFACE,14));bubble.setPadding(dp(12),dp(8),dp(12),dp(8));
                TextView role=text(bubble,user?"You":"Denar",12,user?TEAL:MUTED);role.setTypeface(null,Typeface.BOLD);
                TextView body=text(bubble,item.optString("text"),16,FG);body.setTextIsSelectable(true);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(user?dp(32):0,dp(4),user?0:dp(18),dp(7));messages.addView(bubble,lp);
            }
        }
        if(!activeUsage.isEmpty())text(root,activeUsage,12,MUTED);
        composer=field(root,"Message Denar",draft==null?"":draft,false);
        composer.setSingleLine(false);composer.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        composer.setMaxLines(5);composer.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24000)});
        LinearLayout controls=horizontal(root);half(controls,"Save draft",()->consent(()->send(false,false)),false);half(controls,"Send",()->consent(()->send(true,false)),true);
        if(active!=null){
            JSONArray a=active.optJSONArray("messages");
            if(a!=null&&a.length()>0&&"user".equals(a.optJSONObject(a.length()-1).optString("role")))button(root,"Retry last message",()->consent(()->send(true,true)),false);
        }
        scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private void saveVersion(Outbox queue,byte[] secret,JSONObject payload,long created,String project,long now)throws Exception{
        Wire.Record record=Wire.sealChat(secret,payload);
        queue.add(record,now);
        JSONObject meta=new JSONObject().put("kind","topic").put("origin",payload.getString("origin")).put("version",record.name)
                .put("createdAt",Math.min(created,now)).put("lastActivityAt",now).put("projectId",project==null?JSONObject.NULL:project);
        queue.add(Wire.sealMeta(secret,meta),now);
    }
    private void send(boolean infer,boolean retry){
        if(infer&&provider==null){status.setText("Set up a provider before sending. You can still save the draft.");return;}
        String prompt=composer.getText().toString().trim();
        if(retry&&!prompt.isEmpty()){status.setText("Clear the composer before retrying the last message.");return;}
        if(!retry&&prompt.isEmpty())return;
        final Api.Config config=provider;
        final JSONObject payload;
        final Api.Request apiRequest;
        try{
            payload=active==null?new JSONObject().put("origin",UUID.randomUUID().toString()).put("title",prompt.replaceAll("\\s+"," ").substring(0,Math.min(prompt.replaceAll("\\s+"," ").length(),80))).put("messages",new JSONArray()):new JSONObject(active.toString());
            if(!retry)payload.getJSONArray("messages").put(new JSONObject().put("role","user").put("text",prompt));
            Wire.serializeChat(payload);
            apiRequest=infer?Api.request(config,payload.getJSONArray("messages")):null;
        }catch(Exception e){status.setText("Message is too long or conversation cannot be sent.");return;}
        byte[] secret=key.clone();String account=email,access=token,p=activeProject;long created=activeCreated;int request=generation;
        boolean write=allowWrite;
        setBusy(true,infer?"Saving message · then sending "+apiRequest.included+"/"+apiRequest.total+" context messages…":"Saving encrypted draft…");
        worker.execute(()->{
            JSONObject saved=null;String notice,usage="";
            try{
                Outbox queue=outbox(account);
                saveVersion(queue,secret,payload,created,p,System.currentTimeMillis());saved=new JSONObject(payload.toString());
                if(infer){
                    try{
                        Api.Result reply=Api.send(config,apiRequest);
                        JSONObject answer=new JSONObject(saved.toString());answer.getJSONArray("messages").put(new JSONObject().put("role","assistant").put("text",reply.text));
                        saveVersion(queue,secret,answer,created,p,System.currentTimeMillis());saved=answer;
                        usage=reply.usage()+" · "+apiRequest.included+"/"+apiRequest.total+" context messages";
                        notice=reply.reason.equals("incomplete")||reply.reason.equals("length")?"Response reached its limit · saved":"Response saved";
                    }catch(Api.ApiHttpException e){notice="Provider HTTP "+e.code+" · message saved; retry manually.";}
                    catch(Exception e){notice="Request or response save failed · last saved message retained. Check provider before retrying.";}
                }else notice="Draft saved";
                Catalog next;
                try{next=load(account,access,secret,write);if(access==null)notice+=" · pending sync";}
                catch(Exception cloud){next=load(account,null,secret,false);notice+=" · pending sync";}
                JSONObject finalSaved=saved;String info=notice,stats=usage;Catalog c=next;
                runOnUiThread(()->{if(valid(request)){active=finalSaved;catalog=c;activeUsage=stats;busy=false;showChat(active.optString("title","Conversation"),info,"");}});
            }catch(Exception e){
                JSONObject retained=saved;runOnUiThread(()->{if(valid(request)){busy=false;if(retained!=null){active=retained;showChat(active.optString("title"),"Message saved locally · sync failed","");}else failed("Could not save the message. No API call was made.");}});
            }finally{Arrays.fill(secret,(byte)0);}
        });
    }
    private void showSettings(){
        base("settings","Settings",true);status.setText(email);
        button(root,"Back to chats",()->showList("Conversations"),false);
        text(root,"Provider and model",16,FG);button(root,provider==null?"Configure provider":provider.model+" · "+provider.mode,this::showProvider,true);
        text(root,"Google synchronization",16,FG);button(root,"Reconnect Google",()->connect(false),false);button(root,allowWrite?"Pause uploads":"Enable automatic uploads",()->{
            try{if(allowWrite){writeEnabled(false);showSettings();}else consent(this::showSettings);}catch(Exception e){failed("Could not change sync setting.");}
        },false);
        try{
            DeviceSecrets secrets=new DeviceSecrets(this,email);
            button(root,secrets.has("sync-key")?"Forget remembered unlock":"Remember unlock on this device",()->{
                try{if(secrets.has("sync-key"))secrets.remove("sync-key");else secrets.put("sync-key",Wire.hex(key));showSettings();}
                catch(Exception e){failed("Secure storage unavailable.");}
            },false);
        }catch(Exception ignored){}
        button(root,"Lock",this::lock,false);
        button(root,"Download updates",()->link("https://github.com/alexxx123123/Denar-AI-Mobile/releases"),false);
        button(root,"Source and licence",()->link("https://github.com/alexxx123123/Denar-AI-Mobile/tree/denar-dev/denar-android"),false);
        text(root,"Denar AI 0.2.0 preview",13,MUTED);
    }
    private Runnable providerBack;
    private void showProvider(){
        boolean wasChat=screen.equals("chat");String draft=wasChat?composer.getText().toString():null;
        base("provider","API provider",true);
        Runnable back=()->{if(wasChat)showChat(active==null?"New conversation":active.optString("title"),"",draft);else showSettings();};
        providerBack=back;button(root,"Back",back,false);
        text(root,"Trusted HTTPS API endpoint",13,MUTED);
        EditText endpoint=field(root,"https://api.apiko.app/v1",provider==null?Api.APIKO:provider.base,false);
        text(root,"Model ID",13,MUTED);EditText model=field(root,"gpt-6.2-sol",provider==null?"gpt-6.2-sol":provider.model,false);
        text(root,"API protocol",13,MUTED);Spinner mode=spinner(root,new String[]{Api.RESPONSES,Api.CHAT},provider==null?Api.RESPONSES:provider.mode);
        text(root,"Reasoning effort",13,MUTED);Spinner effort=spinner(root,new String[]{"default","low","medium","high"},provider==null?"medium":provider.effort);
        EditText apiKey=field(root,provider==null?"API key":"New API key (blank keeps saved key)","",true);
        text(root,"Requests use this provider directly and may incur charges. Keys are encrypted on this device. Keep the endpoint trusted.",13,MUTED);
        button(root,"Save provider",()->{
            try{
                String target=endpoint.getText().toString().trim().replaceAll("/+$",""),value=apiKey.getText().toString().trim();
                if(value.isEmpty()&&provider!=null&&target.equals(provider.base))value=provider.key;
                Api.Config cfg=new Api.Config(target,model.getText().toString().trim(),mode.getSelectedItem().toString(),effort.getSelectedItem().toString(),value);
                new AlertDialog.Builder(this).setTitle("Use this provider?").setMessage("Your selected chat context and API key will be sent only to "+cfg.target()+". No automatic provider switching.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{
                        try{new DeviceSecrets(this,email).put("provider",cfg.json().toString());provider=cfg;apiKey.setText("");back.run();}
                        catch(Exception e){failed("Could not securely save provider.");}
                    }).show();
            }catch(Exception e){failed("Check the HTTPS endpoint, model ID and API key. A changed endpoint requires a new key.");}
        },true);
        if(provider==null)button(root,"Recover APIKO key from encrypted backup",()->recover(back,model.getText().toString().trim(),effort.getSelectedItem().toString()),false);
        else button(root,"Remove saved provider",()->new AlertDialog.Builder(this).setTitle("Remove provider from this phone?").setNegativeButton("Cancel",null)
                .setPositiveButton("Remove",(d,w)->{try{new DeviceSecrets(this,email).remove("provider");provider=null;back.run();}catch(Exception e){failed("Unable to remove provider.");}}).show(),false);
    }
    private void recover(Runnable back,String model,String effort){
        if(token==null){failed("Connect Google and unlock sync before recovery.");return;}
        String account=email,access=token;byte[] secret=key.clone();int request=generation;
        setBusy(true,"Checking encrypted provider backup…");
        worker.execute(()->{
            try{
                Drive drive=new Drive(access);if(!account.equalsIgnoreCase(drive.email()))throw new IllegalStateException("Account mismatch");
                JSONArray files=drive.files(Wire.VAULT);
                if(files.length()==0){failure(request,"No backup found. Back up encrypted API keys in Desktop Settings first.");return;}
                JSONObject file=files.getJSONObject(0);
                if(!Wire.VAULT_DESCRIPTION.equals(file.getString("description"))||file.getLong("size")>Wire.VAULT_LIMIT)throw new IllegalStateException("Invalid vault");
                JSONObject vault=Wire.vault(secret,file.getString("name"),new String(drive.download(file),StandardCharsets.UTF_8));
                JSONArray match=Api.matchingApiko(vault);
                if(match.length()!=1){failure(request,"No uniquely matching APIKO preset. Enter a key manually; no credential was restored.");return;}
                JSONArray keys=match.getJSONObject(0).getJSONArray("keys");
                if(keys.length()!=1){failure(request,"Multiple backed-up keys found. Enter the desired key manually.");return;}
                Api.Config cfg=new Api.Config(Api.APIKO,model,Api.RESPONSES,effort,keys.getJSONObject(0).getString("key"));
                runOnUiThread(()->{
                    if(!valid(request))return;busy=false;
                    new AlertDialog.Builder(this).setTitle("Restore APIKO key?").setMessage("The backup matches the standard APIKO HTTPS configuration. Store its key encrypted on this phone. Provider requests are chargeable.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{
                            if(provider!=null)return;
                            try{new DeviceSecrets(this,account).put("provider",cfg.json().toString());provider=cfg;back.run();}catch(Exception e){failed("Could not store the recovered key.");}
                        }).show();
                });
            }catch(Exception e){failure(request,"Could not verify the encrypted API backup.");}finally{Arrays.fill(secret,(byte)0);}
        });
    }
    @Override public void onBackPressed(){
        if(busy)return;
        if(screen.equals("provider")&&providerBack!=null){providerBack.run();}
        else if(screen.equals("chat")||screen.equals("settings")){showList("Conversations");}
        else if(key!=null)lock();else super.onBackPressed();
    }
}
