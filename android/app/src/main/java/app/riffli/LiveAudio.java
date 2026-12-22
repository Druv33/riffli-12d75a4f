package app.riffli;

import android.content.Context;
import android.media.*;
import android.media.audiofx.*;
import android.os.Process;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** 40 ms PCM packets, one microphone owner, bounded playout. No audio files. */
final class LiveAudio implements AutoCloseable {
    interface Consumer { void write(byte[] bytes,int count); }
    private final Context host;
    private final BlockingQueue<byte[]> playback=new ArrayBlockingQueue<>(40);
    private final AtomicInteger epoch=new AtomicInteger();
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private volatile AudioTrack speaker;
    private volatile AudioRecord recorder;
    private volatile boolean closed;
    private final Runnable error;
    private SpeechFocus focus;
    private AcousticEchoCanceler echo;
    private NoiseSuppressor noise;
    LiveAudio(Context host,Runnable error){this.host=host;this.error=error;}

    void prepare(){
        int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException();
        recorder=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(6400,min*2));
        if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException();
        try {
            int id=recorder.getAudioSessionId();
            if(AcousticEchoCanceler.isAvailable()){echo=AcousticEchoCanceler.create(id);if(echo!=null)echo.setEnabled(true);}
            if(NoiseSuppressor.isAvailable()){noise=NoiseSuppressor.create(id);if(noise!=null)noise.setEnabled(true);}
        }catch(RuntimeException ignored){}
        focus=new SpeechFocus(host);
        if(!focus.usable())throw new IllegalStateException();
        int size=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
        speaker=new AudioTrack.Builder().setTransferMode(AudioTrack.MODE_STREAM)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(24000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(size,7200)).build();
        if(speaker.getState()!=AudioTrack.STATE_INITIALIZED)throw new IllegalStateException();
    }

    void stream(BooleanSupplier running,Consumer send){
        if(closed)return;
        io.execute(()->{
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            try{
                recorder.startRecording();
                if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
                byte[] pcm=new byte[1280];
                while(!closed&&running.getAsBoolean()){
                    int n=recorder.read(pcm,0,pcm.length);
                    if(n<0||!focus.usable())throw new IllegalStateException();
                    if(n>0&&!closed&&running.getAsBoolean())send.write(pcm,n);
                }
            }catch(RuntimeException failure){if(!closed)error.run();}
        });
        io.execute(()->{
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            try{
                while(!closed&&running.getAsBoolean()){
                    int version=epoch.get();
                    byte[] bytes=playback.poll(80,TimeUnit.MILLISECONDS);
                    if(bytes==null || version!=epoch.get())continue;
                    speaker.play();
                    int pos=0;
                    while(pos<bytes.length&&version==epoch.get()&&!closed&&running.getAsBoolean()){
                        int n=speaker.write(bytes,pos,Math.min(1920,bytes.length-pos),AudioTrack.WRITE_BLOCKING);
                        if(n<=0)break;
                        pos+=n;
                    }
                }
            }catch(InterruptedException stopped){Thread.currentThread().interrupt();}
            catch(RuntimeException failure){if(!closed)error.run();}
        });
    }
    void play(byte[] data){if(!closed&&data.length>0&&data.length<=96000)playback.offer(data);}
    void interrupt(){
        epoch.incrementAndGet();playback.clear();
        try{if(speaker!=null){speaker.pause();speaker.flush();}}catch(RuntimeException ignored){}
    }
    @Override public void close(){
        if(closed)return;
        closed=true;
        interrupt();
        io.shutdownNow();
        try{if(recorder!=null)recorder.stop();}catch(RuntimeException ignored){}
        if(focus!=null)focus.close();
        if(echo!=null)echo.release();
        if(noise!=null)noise.release();
        if(recorder!=null)recorder.release();
        if(speaker!=null)speaker.release();
    }
}
