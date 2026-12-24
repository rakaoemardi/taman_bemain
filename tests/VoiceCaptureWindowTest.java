package id.tamanbermain.app;
import java.util.Arrays;
public class VoiceCaptureWindowTest {
  static short[] frame(int a){short[] s=new short[VoiceCaptureWindow.FRAME];Arrays.fill(s,(short)a);return s;}
  static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
  public static void main(String[] args){
    short[] silence=frame(0), speech=frame(1000);
    VoiceCaptureWindow a=new VoiceCaptureWindow();
    for(int i=0;i<349;i++)checkSilently(!a.accept(silence,silence.length));
    check(a.accept(silence,silence.length)&&!a.hasSpeech(),"7 detik hening tidak dianggap jawaban");
    VoiceCaptureWindow b=new VoiceCaptureWindow();
    for(int i=0;i<10;i++)checkSilently(!b.accept(speech,speech.length));
    check(b.hasSpeech(),"suara berkelanjutan terdeteksi");
    for(int i=0;i<59;i++)checkSilently(!b.accept(silence,silence.length));
    check(b.accept(silence,silence.length),"berhenti setelah jeda hening 1,2 detik");
    VoiceCaptureWindow c=new VoiceCaptureWindow();
    c.accept(speech,speech.length);for(int i=0;i<15;i++)c.accept(silence,silence.length);
    check(!c.hasSpeech(),"bunyi singkat ditolak");
    VoiceCaptureWindow d=new VoiceCaptureWindow();
    for(int i=0;i<10;i++)d.accept(speech,speech.length);
    for(int i=0;i<45;i++)checkSilently(!d.accept(silence,silence.length));
    for(int i=0;i<10;i++)checkSilently(!d.accept(speech,speech.length));
    check(d.hasSpeech(),"jeda 0,9 detik pada kata majemuk tetap ditangkap");
  }
  static void checkSilently(boolean b){if(!b)throw new AssertionError("Unexpected early endpoint");}
}
