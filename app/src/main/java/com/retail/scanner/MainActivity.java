package com.retail.scanner;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.*;
import android.media.*;
import android.content.Intent;
import android.view.*;
import android.widget.*;
import android.util.Size;
import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.core.resolutionselector.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import com.google.mlkit.vision.barcode.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import java.util.concurrent.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends ComponentActivity {
 PreviewView view; TextView status, result, historyView; Camera camera; ProcessCameraProvider provider; BarcodeScanner scanner; SeekBar zoom; boolean torch=false, all=false; volatile int generation=0; String last=""; long lastTime=0; final ArrayList<String[]> history=new ArrayList<>(); final ExecutorService worker=Executors.newSingleThreadExecutor(); ToneGenerator tone;
 @Override public void onCreate(Bundle b){super.onCreate(b); tone=new ToneGenerator(AudioManager.STREAM_MUSIC,65); LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(12,12,12,12);setContentView(root);
 status=new TextView(this);status.setText("Center the small code. Move back until sharp; tap to focus.");root.addView(status);
 android.widget.FrameLayout frame=new FrameLayout(this);view=new PreviewView(this);view.setScaleType(PreviewView.ScaleType.FIT_CENTER);frame.addView(view,new android.widget.FrameLayout.LayoutParams(-1,-1));TextView cross=new TextView(this);cross.setText("＋");cross.setTextSize(36);cross.setTextColor(0xff00ff88);cross.setGravity(Gravity.CENTER);frame.addView(cross,new android.widget.FrameLayout.LayoutParams(-1,-1));root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
 view.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_UP&&camera!=null){camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(view.getMeteringPointFactory().createPoint(e.getX(),e.getY()),FocusMeteringAction.FLAG_AF|FocusMeteringAction.FLAG_AE).setAutoCancelDuration(3,TimeUnit.SECONDS).build());}return true;});
 zoom=new SeekBar(this);zoom.setMax(100);root.addView(zoom);zoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean user){if(user&&camera!=null)camera.getCameraControl().setLinearZoom(p/100f);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
 LinearLayout row=new LinearLayout(this);root.addView(row);button(row,"Torch",()->{if(camera!=null&&camera.getCameraInfo().hasFlashUnit()){torch=!torch;camera.getCameraControl().enableTorch(torch);}});button(row,"1×",()->{if(camera!=null)camera.getCameraControl().setZoomRatio(1f);});button(row,"DM / All",()->{all=!all;bind();});
 result=new TextView(this);result.setTextSize(23);result.setTextIsSelectable(true);root.addView(result);historyView=new TextView(this);root.addView(historyView);LinearLayout r2=new LinearLayout(this);root.addView(r2);button(r2,"Export CSV",()->export.launch("scans.csv"));button(r2,"Clear",()->{history.clear();last="";result.setText("");historyView.setText("");});
 if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)start();else permission.launch(Manifest.permission.CAMERA);
 }
 void button(LinearLayout row,String label,Runnable action){Button b=new Button(this);b.setText(label);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->action.run());}
 final androidx.activity.result.ActivityResultLauncher<String> permission=registerForActivityResult(new ActivityResultContracts.RequestPermission(),ok->{if(ok)start();else status.setText("Camera permission required");});
 final androidx.activity.result.ActivityResultLauncher<String> export=registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"),uri->{if(uri==null)return;try(java.io.OutputStream out=getContentResolver().openOutputStream(uri)){StringBuilder s=new StringBuilder("time,barcode\n");for(String[] a:history)s.append(csv(a[0])).append(',').append(csv(a[1])).append('\n');out.write(s.toString().getBytes(StandardCharsets.UTF_8));}catch(Exception e){status.setText(e.toString());}});
 String csv(String s){return "\""+s.replace("\"","\"\"")+"\"";}
 void start(){var f=ProcessCameraProvider.getInstance(this);f.addListener(()->{try{provider=f.get();bind();}catch(Exception e){status.setText(e.toString());}},getMainExecutor());}
 @androidx.camera.core.ExperimentalGetImage void bind(){if(provider==null)return;int g=++generation;provider.unbindAll();if(scanner!=null)scanner.close();scanner=BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(all?Barcode.FORMAT_ALL_FORMATS:Barcode.FORMAT_DATA_MATRIX).build());BarcodeScanner decoder=scanner;
 Preview p=new Preview.Builder().build();p.setSurfaceProvider(view.getSurfaceProvider());ResolutionSelector rs=new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(new Size(3840,2160),ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build();ImageAnalysis a=new ImageAnalysis.Builder().setResolutionSelector(rs).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();a.setAnalyzer(worker,proxy->{if(proxy.getImage()==null||g!=generation){proxy.close();return;}int w=proxy.getWidth(),h=proxy.getHeight();try{decoder.process(InputImage.fromMediaImage(proxy.getImage(),proxy.getImageInfo().getRotationDegrees())).addOnSuccessListener(codes->{if(g!=generation)return;status.setText((all?"All formats":"Data Matrix")+" | "+w+" × "+h+" | tap to focus");for(Barcode code:codes){String value=code.getRawValue();if(value!=null)record(value);}}).addOnFailureListener(e->{if(g==generation)status.setText("Decode: "+e.getMessage());}).addOnCompleteListener(t->proxy.close());}catch(Exception e){proxy.close();}});
 try{camera=provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,p,a);torch=false;}catch(Exception e){status.setText("Camera setup failed: "+e.getMessage());}}
 void record(String value){long now=SystemClock.elapsedRealtime();if(value.equals(last)&&now-lastTime<2000){lastTime=now;return;}last=value;lastTime=now;history.add(new String[]{new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(new Date()),value});result.setText(value);historyView.setText("Scans: "+history.size());tone.startTone(ToneGenerator.TONE_PROP_BEEP,120);android.os.Vibrator v=(android.os.Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null&&v.hasVibrator())v.vibrate(VibrationEffect.createOneShot(100,VibrationEffect.DEFAULT_AMPLITUDE));}
 @Override protected void onDestroy(){generation++;if(provider!=null)provider.unbindAll();if(scanner!=null)scanner.close();worker.shutdown();if(tone!=null)tone.release();super.onDestroy();}
}
