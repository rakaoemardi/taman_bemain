package id.tamanbermain.app;

/** Simple energy endpoint detector for short spoken answers at 16 kHz. */
final class VoiceCaptureWindow {
    static final int SAMPLE_RATE=16000;
    static final int FRAME=320; // 20 ms
    static final int MAX_SAMPLES=7*SAMPLE_RATE;
    private int above, silence, elapsed, voicedFrames;
    private boolean speech;
    boolean accept(short[] frame,int length){
        if(length<=0)return false;
        long sum=0;for(int i=0;i<length;i++){long v=frame[i];sum+=v*v;}
        double rms=Math.sqrt((double)sum/length);
        elapsed+=length;
        if(rms>=250){above++;voicedFrames++;silence=0;if(above>=3)speech=true;}
        else {above=0;if(speech)silence+=length;}
        return elapsed>=MAX_SAMPLES||(speech&&voicedFrames>=5&&silence>=SAMPLE_RATE*12/10);
    }
    boolean hasSpeech(){return speech&&voicedFrames>=5;}
}
