package com.viniison.marblerace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private static final int CHOOSE_IMAGE=120;
    private static final int BG=0xFF090E15;
    private static final int SURFACE=0xFF14212D;
    private static final int LIME=0xFFC6F47A;
    private final ArrayList<RaceEngine.Racer> racers=new ArrayList<>();
    private final ExecutorService io=Executors.newFixedThreadPool(4);
    private final ExecutorService autoSaveQueue=Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean backupBusy=
        new java.util.concurrent.atomic.AtomicBoolean(false);
    private RaceEngine race;
    private ModeEngine mini;
    private RaceView preview;
    private MusicLibrary music;
    private TextView musicButton;
    private LinearLayout racerRow;
    private TextView startButton,speedButton,trackButton,modeButton,aspectButton,exportButton;
    private LinearLayout classicTrackRow;
    private int selectedMode=ModeEngine.MIKAN_ELIM+1;
    private int selectedTrack=0;
    private boolean horizontal16x9=false;
    private boolean coreScoreRecorded=false;
    private RaceEngine.Racer pendingPicker;
    private float speed=1;
    private int speedIndex=0;
    private final float[] speeds={1f,1.5f,2f};
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        loadRacers();
        selectedMode=getPreferences(0).getInt("mode_v3",ModeEngine.MIKAN_ELIM+1);
        if(selectedMode<0||selectedMode>ModeEngine.NAMES.length)selectedMode=ModeEngine.MIKAN_ELIM+1;
        selectedTrack=getPreferences(0).getInt("track_v2",0);
        if(selectedTrack<0||selectedTrack>=RaceEngine.TRACK_NAMES.length)selectedTrack=0;
        horizontal16x9=getPreferences(0).getBoolean("aspect_16x9",false);
        race=new RaceEngine(racers,selectedTrack);
        mini=new ModeEngine(racers,Math.max(0,selectedMode-1));
        loadCoreScore();
        music=new MusicLibrary(this);
        makeScreen();
        music.onUpdate(()->updateMusicButton());
    }
    private int dp(float d){return (int)(getResources().getDisplayMetrics().density*d+.5f);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private GradientDrawable outline(int color,int border){
        GradientDrawable d=shape(color,16);d.setStroke(dp(1),border);return d;
    }
    private TextView text(String message,int size,int color,boolean bold){
        TextView v=new TextView(this);
        v.setText(message);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return v;
    }
    private TextView button(String label,boolean primary) {
        TextView b=text(label,13,primary?0xFF112016:Color.WHITE,true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(shape(primary?LIME:0xFF263542,14));
        b.setClickable(true);b.setFocusable(true);
        return b;
    }
    private LinearLayout column(){
        LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;
    }
    private LinearLayout row(){
        LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    private void makeScreen() {
        LinearLayout root=column();root.setBackgroundColor(BG);
        root.setPadding(dp(12),dp(8),dp(12),dp(10));
        setContentView(root);

        LinearLayout brand=row();
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.app_icon);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setBackground(shape(0xFF090D16,12));
        mark.setClipToOutline(true);
        LinearLayout.LayoutParams markLp=new LinearLayout.LayoutParams(dp(44),dp(44));
        markLp.rightMargin=dp(9);
        brand.addView(mark,markLp);
        LinearLayout brandText=column();
        TextView h=text("MARBLE LAB",22,Color.WHITE,true);
        h.setLetterSpacing(.055f);
        brandText.addView(h,new LinearLayout.LayoutParams(-2,dp(31)));
        TextView sub=text("MIKAN ARENA  /  SORTEIO & KIT VIRAL",10,0xFF97B1BF,true);
        sub.setLetterSpacing(.11f);
        brandText.addView(sub);
        brand.addView(brandText,new LinearLayout.LayoutParams(0,-2,1));
        TextView noAds=text("v2.0  •  SEM ADS",10,LIME,true);
        noAds.setGravity(Gravity.CENTER);
        noAds.setBackground(shape(0xFF223A32,12));
        brand.addView(noAds,new LinearLayout.LayoutParams(dp(112),dp(31)));
        root.addView(brand,new LinearLayout.LayoutParams(-1,dp(62)));

        FrameLayout frame=new FrameLayout(this);
        frame.setBackground(outline(SURFACE,0xFF334552));
        frame.setClipToOutline(true);
        LinearLayout.LayoutParams frameParams=new LinearLayout.LayoutParams(-1,0,1);
        frameParams.topMargin=dp(7);frameParams.bottomMargin=dp(11);
        root.addView(frame,frameParams);
        preview=new RaceView();frame.addView(preview,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout modeRow=row();
        LinearLayout modeTitle=column();
        modeTitle.addView(text("TIPO DE JOGO",13,Color.WHITE,true),new LinearLayout.LayoutParams(-1,dp(25)));
        modeTitle.addView(text("Corridas e competições",10,0xFF91A8B3,false));
        modeRow.addView(modeTitle,new LinearLayout.LayoutParams(0,dp(44),1));
        modeButton=button(modeName()+"  ▾",false);
        modeButton.setTextColor(LIME);
        modeRow.addView(modeButton,new LinearLayout.LayoutParams(dp(190),dp(44)));
        modeButton.setOnClickListener(v->selectMode());
        root.addView(modeRow,new LinearLayout.LayoutParams(-1,dp(51)));

        LinearLayout trackRow=row();
        classicTrackRow=trackRow;
        LinearLayout trackCaption=column();
        TextView trackHeading=text("SELECIONAR PISTA",12,0xFFDBE9EE,true);
        trackCaption.addView(trackHeading,new LinearLayout.LayoutParams(-1,dp(21)));
        trackCaption.addView(text("Quatro cenários originais",10,0xFF8FA7B5,false));
        trackRow.addView(trackCaption,new LinearLayout.LayoutParams(0,dp(42),1));
        trackButton=button(RaceEngine.TRACK_NAMES[selectedTrack]+"  ▾",false);
        trackButton.setTextColor(LIME);
        trackRow.addView(trackButton,new LinearLayout.LayoutParams(dp(167),dp(43)));
        trackButton.setOnClickListener(v->selectTrack());
        LinearLayout.LayoutParams trackParams=new LinearLayout.LayoutParams(-1,dp(49));
        trackParams.bottomMargin=dp(4);
        root.addView(trackRow,trackParams);
        trackRow.setVisibility(selectedMode==0?View.VISIBLE:View.GONE);

        LinearLayout controls=row();
        startButton=button("▶  INICIAR",true);
        LinearLayout.LayoutParams startp=new LinearLayout.LayoutParams(0,dp(49),2.1f);
        controls.addView(startButton,startp);
        startButton.setOnClickListener(v->{
            if(selectedMode==0){
                if(race.finished>=race.balls.size() && !race.balls.isEmpty()){
                    race=new RaceEngine(racers,selectedTrack);
                    preview.renderer.resetCamera();
                }
                race.toggle();
                startButton.setText(race.running?"Ⅱ  PAUSAR":"▶  CONTINUAR");
            }else{
                if(mini.winner()!=null || (mini.finished==mini.orbs.size()&&mini.finished>0)){
                    mini=new ModeEngine(racers,Math.max(0,selectedMode-1));
                    loadCoreScore();
                    preview.modeRenderer.resetCamera();
                }
                mini.toggle();
                startButton.setText(mini.running?"Ⅱ  PAUSAR":"▶  CONTINUAR");
            }
            if(selectedMode==0?race.running:mini.running)music.play();
            else music.stop();
        });
        TextView reset=button("↺  RESET",false);
        LinearLayout.LayoutParams resetp=new LinearLayout.LayoutParams(0,dp(49),1.35f);
        resetp.leftMargin=dp(6);
        controls.addView(reset,resetp);
        reset.setOnClickListener(v->{
            race=new RaceEngine(racers,selectedTrack);
            mini=new ModeEngine(racers,Math.max(0,selectedMode-1));
            loadCoreScore();
            music.stop();
            preview.renderer.resetCamera();preview.modeRenderer.resetCamera();
            startButton.setText("▶  INICIAR");preview.invalidate();
        });
        speedButton=button("1×",false);
        LinearLayout.LayoutParams speedp=new LinearLayout.LayoutParams(0,dp(49),.75f);
        speedp.leftMargin=dp(5);controls.addView(speedButton,speedp);
        speedButton.setOnClickListener(v->{
            speedIndex=(speedIndex+1)%speeds.length;
            speed=speeds[speedIndex];
            speedButton.setText(speed==1?"1×":speed==1.5?"1.5×":"2×");
        });
        aspectButton=button(horizontal16x9?"16:9":"9:16",false);
        aspectButton.setTextColor(0xFFFFD166);
        LinearLayout.LayoutParams aspectp=new LinearLayout.LayoutParams(0,dp(49),.88f);
        aspectp.leftMargin=dp(5);controls.addView(aspectButton,aspectp);
        aspectButton.setOnClickListener(v->{
            horizontal16x9=!horizontal16x9;
            getPreferences(0).edit().putBoolean("aspect_16x9",horizontal16x9).apply();
            aspectButton.setText(horizontal16x9?"16:9":"9:16");
            if(exportButton!=null)
                exportButton.setText(horizontal16x9?"●  EXPORTAR MP4 16:9":"●  EXPORTAR MP4 9:16");
            preview.invalidate();
            toast(horizontal16x9?"Formato 16:9 Horizontal (YouTube)":"Formato 9:16 Vertical (Shorts e Kwai)");
        });
        root.addView(controls,new LinearLayout.LayoutParams(-1,dp(49)));

        LinearLayout libraryRow=row();
        musicButton=button("♫  ADICIONAR MÚSICA   ▾",true);
        musicButton.setBackground(shape(0xFFF2D987,14));
        musicButton.setTextColor(0xFF1B2229);
        updateMusicButton();
        libraryRow.addView(musicButton,new LinearLayout.LayoutParams(0,dp(43),1));
        musicButton.setOnClickListener(v->music.showDialog());
        TextView backupButton=button("💾 BACKUP",false);
        LinearLayout.LayoutParams saveParams=new LinearLayout.LayoutParams(dp(115),dp(43));
        saveParams.leftMargin=dp(6);
        libraryRow.addView(backupButton,saveParams);
        backupButton.setOnClickListener(v->showDataMenu());
        LinearLayout.LayoutParams musicParams=new LinearLayout.LayoutParams(-1,dp(43));
        musicParams.topMargin=dp(7);
        root.addView(libraryRow,musicParams);

        LinearLayout toolbar=row();
        LinearLayout titles=column();
        TextView title=text("PERSONAGENS",14,Color.WHITE,true);
        title.setLetterSpacing(.05f);
        titles.addView(title,new LinearLayout.LayoutParams(-1,dp(23)));
        titles.addView(text("Toque para foto/nome",10,0xFF91A8B3,false));
        toolbar.addView(titles,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView raffleBtn=button("🎲 SORTEAR",false);
        raffleBtn.setTextColor(0xFFFFD166);
        LinearLayout.LayoutParams rfp=new LinearLayout.LayoutParams(dp(106),dp(39));
        rfp.rightMargin=dp(6);
        toolbar.addView(raffleBtn,rfp);
        raffleBtn.setOnClickListener(v->new CharacterRaffle(this,io).showMenu(newList->{
            racers.clear();
            racers.addAll(newList);
            refresh();
        }));
        TextView add=button("+ NOVO",false);
        add.setTextColor(LIME);
        toolbar.addView(add,new LinearLayout.LayoutParams(dp(84),dp(39)));
        add.setOnClickListener(v->addRacer());
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,dp(52));tp.topMargin=dp(9);
        root.addView(toolbar,tp);
        
        HorizontalScrollView scroller=new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        racerRow=row();racerRow.setPadding(0,dp(4),0,dp(6));
        scroller.addView(racerRow);
        root.addView(scroller,new LinearLayout.LayoutParams(-1,dp(107)));
        redrawRacers();

        LinearLayout bottomActions=row();
        exportButton=button(horizontal16x9?"●  EXPORTAR MP4 16:9":"●  EXPORTAR MP4 9:16",true);
        bottomActions.addView(exportButton,new LinearLayout.LayoutParams(0,dp(48),1.35f));
        exportButton.setOnClickListener(v->exportVideo());

        TextView kitButton=button("🚀 KIT YT & KWAI",false);
        kitButton.setBackground(shape(0xFFFF6B35,14));
        kitButton.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams kitParams=new LinearLayout.LayoutParams(0,dp(48),1f);
        kitParams.leftMargin=dp(6);
        bottomActions.addView(kitButton,kitParams);
        kitButton.setOnClickListener(v->openPostingKit());

        LinearLayout.LayoutParams exp=new LinearLayout.LayoutParams(-1,dp(48));
        exp.topMargin=dp(7);
        root.addView(bottomActions,exp);

        TextView foot=text("v2.0 • MIKAN STUDIO • YOUTUBE & KWAI",10,0xFF859BA7,true);
        foot.setLetterSpacing(.065f);foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(25));root.addView(foot,fp);
    }
    private String currentWinnerName(){
        if(selectedMode==0 && race!=null && race.winner()!=null)return race.winner().racer.name;
        if(selectedMode!=0 && mini!=null && mini.winner()!=null)return mini.winner().racer.name;
        return null;
    }
    private void openPostingKit(){
        new PostingKitDialog(this).show(racers,modeName(),currentWinnerName(),horizontal16x9);
    }
    private void updateMusicButton(){
        if(musicButton==null || music==null)return;
        musicButton.setText(music.hasTrack()?
            "♫  "+music.label()+"   •  ALTERAR ▾":
            "♫  SEM MÚSICA  •  TOQUE PARA ADICIONAR ▾");
    }
    private class RaceView extends View {
        final RaceRenderer renderer=new RaceRenderer();
        final ModeRenderer modeRenderer=new ModeRenderer();
        long last=System.nanoTime();
        float accumulator=0f;
        RaceView(){super(MainActivity.this);setLayerType(View.LAYER_TYPE_HARDWARE,null);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            long now=System.nanoTime();
            float dt=Math.min(.12f,Math.max(0,(now-last)/1000000000f));
            last=now;
            boolean playing=selectedMode==0?race!=null&&race.running:mini!=null&&mini.running;
            // The app and MP4 use the exact same fixed 30 Hz steps.
            if(playing){
                accumulator+=dt*speed;
                int steps=0;
                while(accumulator>=1f/30f && steps<6){
                    if(selectedMode==0)race.advance(1f/30f);
                    else mini.advance(1f/30f);
                    accumulator-=1f/30f;
                    steps++;
                }
                if(steps>=6)accumulator=0;
            }else accumulator=0;
            if(selectedMode==0){
                if(race!=null)renderer.render(canvas,race,false);
                if(race!=null && !race.running && race.finished==race.balls.size() && race.finished>0 && startButton!=null)
                    startButton.setText("▶  NOVA CORRIDA");
            }else{
                if(mini!=null)recordCoreWinOnce();
                if(mini!=null)modeRenderer.render(canvas,mini,false);
                if(mini!=null && !mini.running && mini.winner()!=null && startButton!=null)
                    startButton.setText("▶  NOVA DISPUTA");
            }
            postInvalidateOnAnimation();
        }
    }
    private void redrawRacers(){
        if(racerRow==null)return;
        racerRow.removeAllViews();
        for(int i=0;i<racers.size();i++){
            final RaceEngine.Racer racer=racers.get(i);
            LinearLayout card=column();card.setGravity(Gravity.CENTER);
            card.setBackground(outline(0xFF192733,0xFF304452));
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(91),dp(93));
            if(i>0)cp.leftMargin=dp(7);
            racerRow.addView(card,cp);
            FrameLayout circle=new FrameLayout(this);
            ImageView photo=new ImageView(this);
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photo.setBackground(shape(racer.color,99));
            photo.setClipToOutline(true);
            if(racer.avatar!=null)photo.setImageBitmap(racer.avatar);
            else{
                TextView letter=text(racer.name.isEmpty()?"?":racer.name.substring(0,1).toUpperCase(Locale.ROOT),22,0xFF10201A,true);
                letter.setGravity(Gravity.CENTER);
                circle.addView(letter,new FrameLayout.LayoutParams(-1,-1));
            }
            circle.addView(photo,0,new FrameLayout.LayoutParams(-1,-1));
            card.addView(circle,new LinearLayout.LayoutParams(dp(47),dp(47)));
            TextView name=text(racer.name,11,Color.WHITE,true);
            name.setGravity(Gravity.CENTER);name.setSingleLine();name.setMaxWidth(dp(82));name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(name,new LinearLayout.LayoutParams(-1,dp(24)));
            TextView edit=text("EDITAR",9,LIME,true);edit.setGravity(Gravity.CENTER);
            card.addView(edit);
            card.setOnClickListener(v->editRacer(racer));
        }
    }
    private void refresh(){
        music.stop();
        race=new RaceEngine(racers,selectedTrack);
        mini=new ModeEngine(racers,Math.max(0,selectedMode-1));
        loadCoreScore();
        if(preview!=null){preview.renderer.resetCamera();preview.modeRenderer.resetCamera();preview.invalidate();}
        if(startButton!=null)startButton.setText("▶  INICIAR");
        redrawRacers();saveRacers();
    }
    private void loadCoreScore(){
        coreScoreRecorded=false;
        if(mini!=null&&mini.coreBattle!=null){
            android.content.SharedPreferences score=getSharedPreferences("core_score_v1",MODE_PRIVATE);
            mini.coreBattle.winTotals[0]=score.getInt("blue",0);
            mini.coreBattle.winTotals[1]=score.getInt("red",0);
        }
    }
    private void recordCoreWinOnce(){
        if(selectedMode!=ModeEngine.CORE+1||mini==null||
            mini.coreBattle==null||!mini.coreBattle.finished||coreScoreRecorded)return;
        coreScoreRecorded=true;
        int side=mini.coreBattle.winner;
        if(side<0||side>1)return;
        android.content.SharedPreferences score=getSharedPreferences("core_score_v1",MODE_PRIVATE);
        String key=side==0?"blue":"red";
        int wins=score.getInt(key,0)+1;
        score.edit().putInt(key,wins).apply();
        mini.coreBattle.winTotals[side]=wins;
    }
    private String modeName(){
        return selectedMode==0?"CORRIDA CLÁSSICA":ModeEngine.NAMES[selectedMode-1];
    }
    private void selectMode(){
        music.stop();
        String[] names=new String[ModeEngine.NAMES.length+1];
        names[0]="CORRIDA CLÁSSICA — pista longa com obstáculos";
        for(int i=0;i<ModeEngine.NAMES.length;i++)
            names[i+1]=ModeEngine.NAMES[i]+" — "+ModeEngine.DESCRIPTIONS[i];
        new AlertDialog.Builder(this).setTitle("ESCOLHA O MODO")
            .setSingleChoiceItems(names,selectedMode,(dialog,which)->{
                selectedMode=which;
                getPreferences(0).edit().putInt("mode_v3",selectedMode).apply();
                modeButton.setText(modeName()+"  ▾");
                classicTrackRow.setVisibility(selectedMode==0?View.VISIBLE:View.GONE);
                refresh();dialog.dismiss();
            }).setNegativeButton("Cancelar",null).show();
    }
    private void selectTrack(){
        String[] names=new String[RaceEngine.TRACK_NAMES.length];
        for(int i=0;i<names.length;i++)
            names[i]=RaceEngine.TRACK_NAMES[i]+"  —  "+RaceEngine.TRACK_DETAILS[i];
        new AlertDialog.Builder(this)
            .setTitle("ESCOLHER PISTA")
            .setSingleChoiceItems(names,selectedTrack,(dialog,which)->{
                selectedTrack=which;
                getPreferences(0).edit().putInt("track_v2",selectedTrack).apply();
                trackButton.setText(RaceEngine.TRACK_NAMES[selectedTrack]+"  ▾");
                refresh();
                dialog.dismiss();
            })
            .setNegativeButton("Cancelar",null).show();
    }

    private void addRacer(){
        if(racers.size()>=8){toast("Limite de 8 corredores.");return;}
        int i=racers.size();
        RaceEngine.Racer racer=new RaceEngine.Racer("CORREDOR "+(i+1),"",null,RaceEngine.PALETTE[i]);
        racers.add(racer);refresh();editRacer(racer);
    }
    private void editRacer(RaceEngine.Racer racer) {
        String[] choices={"✎  Renomear","▣  Escolher imagem da galeria",
            "⌕  Buscar PNG / GIF online","●  Escolher cor do rastro","◯  Remover imagem","×  Excluir corredor"};
        new AlertDialog.Builder(this)
            .setTitle("EDITAR • "+racer.name)
            .setItems(choices,(dlg,n)->{
                switch(n){
                    case 0:rename(racer);break;
                    case 1:chooseGallery(racer);break;
                    case 2:new OnlineImageSearch(this,io).open((bitmap,title)->{
                        new PortraitCropper(this,bitmap,cut->saveAvatarAsync(racer,cut)).show();
                    });break;
                    case 3:chooseColor(racer);break;
                    case 4:racer.avatar=null;racer.imagePath="";refresh();break;
                    case 5:
                        if(racers.size()<=2){toast("A corrida precisa de pelo menos 2 corredores.");return;}
                        new AlertDialog.Builder(this).setMessage("Remover "+racer.name+"?")
                        .setNegativeButton("Cancelar",null)
                        .setPositiveButton("Remover",(d,w)->{racers.remove(racer);refresh();}).show();
                        break;
                }
            }).setNegativeButton("Voltar",null).show();
    }
    private void chooseColor(RaceEngine.Racer racer){
        String[] colors={"CORAL","AZUL","LARANJA","LILÁS","MENTA","AMARELO","ROSA","BRANCO"};
        int selected=0;
        for(int i=0;i<RaceEngine.PALETTE.length;i++){
            if(RaceEngine.PALETTE[i]==racer.color){selected=i;break;}
        }
        new AlertDialog.Builder(this).setTitle("COR DA BOLINHA E DO RASTRO")
            .setSingleChoiceItems(colors,selected,(dialog,which)->{
                racer.color=RaceEngine.PALETTE[which];
                refresh();dialog.dismiss();
            }).setNegativeButton("Cancelar",null).show();
    }
    private void rename(RaceEngine.Racer racer) {
        EditText edit=new EditText(this);edit.setSingleLine(true);
        edit.setText(racer.name);edit.setSelectAllOnFocus(true);
        LinearLayout container=column();container.setPadding(dp(24),0,dp(24),0);
        container.addView(edit);
        new AlertDialog.Builder(this).setTitle("Nome do corredor")
            .setView(container).setNegativeButton("Cancelar",null)
            .setPositiveButton("Salvar",(d,w)->{
                String n=edit.getText().toString().trim();
                if(n.isEmpty()){toast("Digite um nome.");return;}
                racer.name=n.length()>24?n.substring(0,24):n;refresh();
            }).show();
    }
    private void showDataMenu(){
        if(backupBusy.get()){
            toast("Aguarde o backup ou a restauração terminar.");
            return;
        }
        String[] choices={
            "SALVAR NOVO BACKUP • cria ZIP completo",
            "RESTAURAR BACKUP • abre ZIP já salvo",
            "Como preservar meus dados nas atualizações"
        };
        new AlertDialog.Builder(this).setTitle("DADOS DOS CORREDORES")
            .setItems(choices,(dialog,which)->{
                if(which==0) {
                    Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.setType("application/zip");
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    String date=new java.text.SimpleDateFormat(
                        "yyyyMMdd-HHmmss",java.util.Locale.US).format(new java.util.Date());
                    i.putExtra(Intent.EXTRA_TITLE,
                        "MarbleLab_backup_"+date+".zip");
                    startActivityForResult(i,RacerBackup.SAVE_REQUEST);
                }else if(which==1){
                    Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i,RacerBackup.RESTORE_REQUEST);
                }else{
                    new AlertDialog.Builder(this)
                        .setMessage("Na atualização normal, o Android mantém os dados. Se precisar desinstalar, salve um backup antes, porque a desinstalação apaga o armazenamento interno do app.")
                        .setPositiveButton("Entendi",null).show();
                }
            }).setNegativeButton("Fechar",null).show();
    }
    private AlertDialog showBackupProgress(String title,String message){
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(title)
            .setMessage(message).setCancelable(false).create();
        dlg.show();
        return dlg;
    }
    private void saveCreatorBackup(Uri uri){
        if(!backupBusy.compareAndSet(false,true)){
            toast("Aguarde a operação anterior terminar.");return;
        }
        ArrayList<RaceEngine.Racer> snapshot=new ArrayList<>(racers);
        final int mode=selectedMode,track=selectedTrack;
        AlertDialog progress=showBackupProgress("Salvando backup completo",
            "Copiando personagens e músicas para um ZIP seguro. Pode levar alguns minutos. Não feche o aplicativo.");
        io.execute(()->{
            try{
                StudioBackup.write(this,uri,snapshot,mode,track,music);
                runOnUiThread(()->{
                    backupBusy.set(false);
                    progress.dismiss();
                    new AlertDialog.Builder(this).setTitle("Backup verificado!")
                        .setMessage("Personagens e músicas foram gravados e conferidos. Guarde o novo ZIP fora do aplicativo.")
                        .setPositiveButton("OK",null).show();
                });
            }catch(Exception e){
                runOnUiThread(()->{
                    backupBusy.set(false);
                    progress.dismiss();
                    new AlertDialog.Builder(this).setTitle("Backup NÃO concluído")
                        .setMessage((e.getMessage()==null?"Não foi possível verificar os arquivos.":e.getMessage())+
                            "\n\nNão use o ZIP que falhou. Seus corredores e músicas atuais foram mantidos.")
                        .setPositiveButton("Entendi",null).show();
                });
            }
        });
    }
    private void restoreCreatorBackup(Uri uri){
        if(backupBusy.get()){toast("Espere o backup em andamento terminar.");return;}
        new AlertDialog.Builder(this).setTitle("Restaurar um backup existente?")
            .setMessage("Escolha apenas um ZIP que tenha sido salvo até o fim. O arquivo será verificado antes de alterar os corredores ou a biblioteca de músicas. Backups JSON antigos também são aceitos.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Verificar e restaurar",(dialog,which)->{
                if(!backupBusy.compareAndSet(false,true)){
                    toast("Já existe outra operação em andamento.");return;
                }
                AlertDialog progress=showBackupProgress("Verificando backup",
                    "Checando o ZIP, os arquivos de música e os personagens antes de restaurar...");
                io.execute(()->{
                    try{
                        StudioBackup.Loaded backup=StudioBackup.read(this,uri);
                        runOnUiThread(()->{
                            backupBusy.set(false);
                            progress.dismiss();
                            music.stop();
                            racers.clear();racers.addAll(backup.creator.racers);
                            selectedMode=backup.creator.mode;selectedTrack=backup.creator.track;
                            if(backup.hasMusic)
                                music.restoreTracks(backup.music,backup.selected,backup.shuffle);
                            getPreferences(0).edit()
                                .putInt("mode_v3",selectedMode)
                                .putInt("track_v2",selectedTrack).apply();
                            modeButton.setText(modeName()+"  ▾");
                            trackButton.setText(RaceEngine.TRACK_NAMES[selectedTrack]+"  ▾");
                            classicTrackRow.setVisibility(selectedMode==0?View.VISIBLE:View.GONE);
                            refresh();
                            toast(backup.hasMusic?"Corredores e músicas restaurados!":"Corredores restaurados!");
                        });
                    }catch(Exception e){
                        runOnUiThread(()->{
                            backupBusy.set(false);
                            progress.dismiss();
                            new AlertDialog.Builder(this)
                                .setTitle("Não foi possível restaurar")
                                .setMessage((e.getMessage()==null?"Arquivo de backup inválido.":e.getMessage())+
                                    "\n\nNada foi substituído. Não apague o ZIP antigo. Se os dados ainda estiverem no app, use SALVAR NOVO BACKUP.")
                                .setPositiveButton("OK",null).show();
                        });
                    }
                });
            }).show();
    }
    private void chooseGallery(RaceEngine.Racer racer){
        pendingPicker=racer;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent,CHOOSE_IMAGE);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==RacerBackup.SAVE_REQUEST || request==RacerBackup.RESTORE_REQUEST){
            if(result==RESULT_OK && data!=null && data.getData()!=null){
                if(request==RacerBackup.SAVE_REQUEST)saveCreatorBackup(data.getData());
                else restoreCreatorBackup(data.getData());
            }
            return;
        }
        if(request==MusicLibrary.PICK_AUDIO){
            if(result==RESULT_OK)music.onPickerResult(data);
            return;
        }
        if(request!=CHOOSE_IMAGE||result!=RESULT_OK||data==null||data.getData()==null||pendingPicker==null)return;
        RaceEngine.Racer target=pendingPicker;
        Uri uri=data.getData();
        io.execute(()->{
            try{
                BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,bounds);}
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;
                while(Math.max(bounds.outWidth,bounds.outHeight)/opts.inSampleSize>650)opts.inSampleSize*=2;
                Bitmap bitmap;
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    bitmap=BitmapFactory.decodeStream(in,null,opts);
                }
                if(bitmap==null)throw new Exception("Imagem não compatível");
                runOnUiThread(()->new PortraitCropper(this,bitmap,cut->saveAvatarAsync(target,cut)).show());
            }catch(Exception e){runOnUiThread(()->toast("Não foi possível ler essa imagem."));}
        });
    }
    private void saveAvatarAsync(RaceEngine.Racer racer,Bitmap bitmap){
        toast("Adicionando imagem...");
        io.execute(()->{
            try{
                saveAvatar(racer,bitmap);
                runOnUiThread(()->{refresh();toast("Imagem adicionada!");});
            }catch(Exception e){runOnUiThread(()->toast("Falha ao salvar a imagem."));}
        });
    }
    private void saveAvatar(RaceEngine.Racer racer,Bitmap bitmap)throws Exception{
        int max=Math.max(bitmap.getWidth(),bitmap.getHeight());
        float factor=Math.min(1,384f/Math.max(1,max));
        int w=Math.max(1,Math.round(bitmap.getWidth()*factor));
        int h=Math.max(1,Math.round(bitmap.getHeight()*factor));
        Bitmap scaled=Bitmap.createScaledBitmap(bitmap,w,h,true);
        File dir=new File(getFilesDir(),"avatars");
        if(!dir.exists()&&!dir.mkdirs())throw new Exception("Sem espaço para avatares");
        File out=new File(dir,"avatar_"+System.nanoTime()+".png");
        try(FileOutputStream stream=new FileOutputStream(out)){
            if(!scaled.compress(Bitmap.CompressFormat.PNG,100,stream))throw new Exception("Falha ao salvar PNG");
        }
        // Background processing finishes before the UI and race reference are rebuilt.
        racer.imagePath=out.getAbsolutePath();
        racer.avatar=scaled;
    }
    private void loadRacers() {
        try{
            String stored=getPreferences(0).getString("racers_v1","");
            if(!stored.isEmpty()){
                JSONArray a=new JSONArray(stored);
                for(int i=0;i<a.length() && i<8;i++){
                    JSONObject o=a.getJSONObject(i);
                    String path=o.optString("path","");
                    Bitmap b=null;
                    if(!path.isEmpty())b=BitmapFactory.decodeFile(path);
                    racers.add(new RaceEngine.Racer(o.optString("name","CORREDOR "+(i+1)),
                        path,b,o.optInt("color",RaceEngine.PALETTE[i])));
                }
            }
        }catch(Exception ignored){}
        if(racers.size()<2){
            racers.clear();
            try{
                RacerBackup.Loaded recovered=RacerBackup.autoRestore(this);
                if(recovered!=null&&recovered.racers.size()>=2){
                    racers.addAll(recovered.racers);
                    getPreferences(0).edit().putInt("mode_v3",recovered.mode)
                        .putInt("track_v2",recovered.track).apply();
                }
            }catch(Exception ignored){}
        }
        if(racers.size()<2){
            racers.clear();
            String[] defaults={"TURBO","NEON","COMETA","FLASH","PIXEL","RAIO"};
            for(int i=0;i<defaults.length;i++)
                racers.add(new RaceEngine.Racer(defaults[i],"",null,RaceEngine.PALETTE[i]));
        }
    }
    private void saveRacers(){
        try{
            JSONArray array=new JSONArray();
            for(RaceEngine.Racer r:racers){
                JSONObject o=new JSONObject();
                o.put("name",r.name);o.put("path",r.imagePath);o.put("color",r.color);
                array.put(o);
            }
            getPreferences(0).edit().putString("racers_v1",array.toString()).apply();
            // Names and actual avatar PNGs are snapshotted after every change.
            ArrayList<RaceEngine.Racer> snapshot=new ArrayList<>(racers);
            final int mode=selectedMode,track=selectedTrack;
            autoSaveQueue.execute(()->{
                try{RacerBackup.autoSave(this,snapshot,mode,track);}
                catch(Exception ignored){}
            });
        }catch(Exception ignored){}
    }
    private void exportVideo(){
        if(racers.size()<2){toast("Adicione pelo menos dois corredores.");return;}
        AtomicBoolean cancel=new AtomicBoolean(false);
        LinearLayout pane=column();pane.setPadding(dp(24),dp(10),dp(24),dp(12));
        TextView message=text("Preparando vídeo vertical...",14,Color.WHITE,false);
        pane.addView(message,new LinearLayout.LayoutParams(-1,dp(42)));
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);pane.addView(bar,new LinearLayout.LayoutParams(-1,dp(12)));
        TextView advice=text("Preparando GPU para exportar mais rápido. Mantenha o app aberto.",12,0xFF94ACB8,false);
        advice.setPadding(0,dp(16),0,0);
        pane.addView(advice);
        AlertDialog progressDialog=new AlertDialog.Builder(this).setTitle("EXPORTANDO SHORT")
            .setView(pane).setNegativeButton("Cancelar",(d,w)->cancel.set(true))
            .setCancelable(false).create();
        progressDialog.show();
        // Snapshot: racing changes after export do not modify the export.
        ArrayList<RaceEngine.Racer> snapshot=new ArrayList<>(racers);
        final int exportTrack=selectedTrack,exportMode=selectedMode;
        final boolean exportWide=horizontal16x9;
        final String exportMusic=music.selectedUri();
        // Preserve this particular race for consistent exports (same winner and map).
        final long exportSeed=exportMode==0?race.seed:mini.seed;
        final String[] audioWarning={null};
        final long startedAt=SystemClock.elapsedRealtime();
        io.execute(()->{
            try{
                Uri video=VideoExporter.export(this,snapshot,exportTrack,exportMode,exportSeed,exportWide,exportMusic,
                    new VideoExporter.Progress(){
                        @Override public void update(int pct){
                            runOnUiThread(()->{if(!cancel.get()){
                                bar.setProgress(pct);
                                long elapsed=(SystemClock.elapsedRealtime()-startedAt)/1000L;
                                message.setText("Exportando... "+pct+"% • "+elapsed+"s");
                            }});
                        }
                        @Override public void stage(String stage){
                            runOnUiThread(()->{if(!cancel.get())advice.setText(stage);});
                        }
                        @Override public void musicWarning(String warning){
                            audioWarning[0]=warning;
                        }
                    },cancel);
                runOnUiThread(()->{
                    progressDialog.dismiss();
                    toast("Vídeo salvo em Filmes/MarbleRace!");
                    new AlertDialog.Builder(this).setTitle("VÍDEO PRONTO!")
                        .setMessage("O MP4 foi salvo em Filmes/MarbleRace ("+(exportWide?"1280×720 16:9":"720×1280 9:16")+"). "+
                            (audioWarning[0]!=null?"ATENÇÃO: trilha não incorporada. "+audioWarning[0]:
                            (exportMusic==null?"Vídeo sem música. Adicione no editor antes de publicar.":
                            "Música incorporada ao vídeo. Confira volume e crédito da faixa.")))
                        .setNegativeButton("Fechar",null)
                        .setNeutralButton("🚀 Kit YT/Kwai",(d,w)->openPostingKit())
                        .setPositiveButton("Abrir vídeo",(d,w)->{
                            Intent i=new Intent(Intent.ACTION_VIEW);
                            i.setDataAndType(video,"video/mp4");
                            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            try{startActivity(i);}catch(Exception e){toast("Abra o vídeo pela galeria.");}
                        }).show();
                });
            }catch(Exception error){
                runOnUiThread(()->{
                    progressDialog.dismiss();
                    if(cancel.get()){toast("Exportação cancelada.");return;}
                    new AlertDialog.Builder(this).setTitle("Não foi possível exportar")
                        .setMessage(error.getMessage()+"\n\nAlternativa: use o gravador de tela do Android durante a corrida.")
                        .setPositiveButton("Entendi",null).show();
                });
            }
        });
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override protected void onPause(){
        super.onPause();
        if(music!=null)music.stop();
        if(race!=null && race.running){race.running=false;if(startButton!=null)startButton.setText("▶  CONTINUAR");}
        if(mini!=null && mini.running){mini.running=false;if(startButton!=null)startButton.setText("▶  CONTINUAR");}
    }
    @Override protected void onDestroy(){if(music!=null)music.close();autoSaveQueue.shutdown();io.shutdownNow();super.onDestroy();}
}
