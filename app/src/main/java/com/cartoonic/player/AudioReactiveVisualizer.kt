package com.cartoonic.player

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max

/**
 * OpenGL ES 2.0 audio-reactive visualizer for local playback.
 * This is an original shader renderer, not a bundled MilkDrop/projectM engine.
 */
class AudioReactiveVisualizerView(context: Context) : GLSurfaceView(context) {
    private val visualizerRenderer = AudioReactiveRenderer()
    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(visualizerRenderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
    fun updateAudio(bands: FloatArray, active: Boolean, mode: Int, preset: Int) {
        visualizerRenderer.update(bands, active, mode, preset)
    }
}

@Composable
fun AudioReactiveScene(
    bands: FloatArray,
    active: Boolean,
    mode: Int,
    preset: Int,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalContext.current as? LifecycleOwner
    val surfaceView = remember { mutableStateOf<AudioReactiveVisualizerView?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> surfaceView.value?.onResume()
                Lifecycle.Event.ON_PAUSE -> surfaceView.value?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            surfaceView.value?.onPause()
            surfaceView.value = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context -> AudioReactiveVisualizerView(context).also { surfaceView.value = it } },
        update = { view ->
            surfaceView.value = view
            view.updateAudio(bands, active, mode, preset)
        }
    )
}

private class AudioReactiveRenderer : GLSurfaceView.Renderer {
    private val vertices = floatArrayOf(-1f,-1f, 1f,-1f, -1f,1f, 1f,1f)
    private lateinit var vertexBuffer: FloatBuffer
    @Volatile private var audio = FloatArray(48)
    @Volatile private var active = false
    @Volatile private var mode = 0
    @Volatile private var preset = 0
    private var program = 0
    private var startNanos = 0L
    private var position = 0
    private var timeLocation = 0
    private var bassLocation = 0
    private var midLocation = 0
    private var highLocation = 0
    private var modeLocation = 0
    private var presetLocation = 0
    private var bandsLocation = 0

    fun update(values: FloatArray, isActive: Boolean, sceneMode: Int, scenePreset: Int) {
        audio = values.copyOf(48)
        active = isActive
        mode = sceneMode
        preset = scenePreset
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        startNanos = System.nanoTime()
        vertexBuffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vertexBuffer.put(vertices).position(0)
        val vertex = """
            attribute vec2 aPosition;
            varying vec2 vUv;
            void main(){ vUv=aPosition*0.5+0.5; gl_Position=vec4(aPosition,0.0,1.0); }
        """.trimIndent()
        val fragment = """
            precision highp float;
            varying vec2 vUv;
            uniform float uTime;
            uniform float uBass;
            uniform float uMid;
            uniform float uHigh;
            uniform float uMode;
            uniform float uPreset;
            uniform float uBands[48];
            #define PI 3.14159265359
            vec3 palette(float t){
              vec3 a=vec3(0.50,0.48,0.52);
              vec3 b=vec3(0.50,0.50,0.50);
              vec3 c=vec3(1.0,0.85,0.70);
              vec3 d=vec3(0.00,0.12,0.25)+vec3(uPreset*0.013,0.0,uPreset*0.007);
              return a+b*cos(6.28318*(c*t+d));
            }
            void main(){
              vec2 p=(vUv-0.5)*vec2(1.0,0.72);
              float t=uTime*(0.20+uBass*0.65);
              float energy=uBass*0.65+uMid*0.25+uHigh*0.10;
              float angle=atan(p.y,p.x);
              float radius=length(p)+0.0001;
              float sectors=5.0+mod(uPreset,8.0);
              float kaleido=abs(mod(angle*sectors/PI,2.0)-1.0);
              float tunnel=1.0/radius+0.35*sin(angle*6.0+t);
              float bands=0.0;
              for(int i=0;i<48;i++){ bands+=uBands[i]*exp(-abs(float(i)-radius*22.0)*0.12); }
              bands/=8.0;
              float plasma=sin(p.x*8.0+t*2.0+sin(p.y*7.0-t));
              plasma+=sin(p.y*10.0-t*1.4+cos(p.x*6.0+t));
              float rings=sin((radius*22.0-t*3.0)+bands*3.0);
              float field;
              if(uMode<0.5){ field=0.5+0.5*sin(float(int((vUv.x)*48.0))*0.7+t+bands*4.0); }
              else if(uMode<1.5){ field=0.5+0.5*sin(tunnel*0.7+kaleido*5.0+t); }
              else if(uMode<2.5){ field=0.5+0.5*sin(plasma*1.8+rings); }
              else if(uMode<3.5){ field=0.5+0.5*cos(radius*28.0-t*4.0+energy*5.0); }
              else { field=0.5+0.5*sin(p.y*18.0+sin(p.x*5.0+t)*2.0+t); }
              float glow=exp(-radius*(2.5-uBass*0.8));
              float detail=0.5+0.5*sin((kaleido*7.0+plasma*0.8+t)*3.0);
              vec3 col=palette(field*0.72+detail*0.20+uPreset*0.017);
              col*=0.30+field*0.85+glow*0.7+energy*0.8;
              col+=vec3(0.85,0.015,0.025)*pow(max(0.0,1.0-radius*1.5),3.0)*(0.2+uBass);
              col+=vec3(0.02,0.30,0.65)*pow(max(0.0,rings),5.0)*0.25;
              float vignette=smoothstep(1.1,0.12,length(p));
              gl_FragColor=vec4(col*vignette,1.0);
            }
        """.trimIndent()
        program = linkProgram(vertex, fragment)
        timeLocation = GLES20.glGetUniformLocation(program, "uTime")
        bassLocation = GLES20.glGetUniformLocation(program, "uBass")
        midLocation = GLES20.glGetUniformLocation(program, "uMid")
        highLocation = GLES20.glGetUniformLocation(program, "uHigh")
        modeLocation = GLES20.glGetUniformLocation(program, "uMode")
        presetLocation = GLES20.glGetUniformLocation(program, "uPreset")
        bandsLocation = GLES20.glGetUniformLocation(program, "uBands")
        GLES20.glClearColor(0f,0f,0f,1f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { GLES20.glViewport(0,0,width,height) }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (program == 0) return
        val values = audio
        var bass=0f; var mid=0f; var high=0f
        for(i in values.indices){ when { i<8 -> bass+=values[i]; i<25 -> mid+=values[i]; else -> high+=values[i] } }
        bass=(bass/8f).coerceIn(0f,1f); mid=(mid/17f).coerceIn(0f,1f); high=(high/23f).coerceIn(0f,1f)
        val elapsed=(System.nanoTime()-startNanos)/1_000_000_000f
        GLES20.glUseProgram(program)
        val a=GLES20.glGetAttribLocation(program,"aPosition")
        GLES20.glEnableVertexAttribArray(a)
        vertexBuffer.position(0)
        GLES20.glVertexAttribPointer(a,2,GLES20.GL_FLOAT,false,0,vertexBuffer)
        GLES20.glUniform1f(timeLocation,elapsed)
        GLES20.glUniform1f(bassLocation,if(active) bass else 0.05f)
        GLES20.glUniform1f(midLocation,if(active) mid else 0.03f)
        GLES20.glUniform1f(highLocation,if(active) high else 0.02f)
        GLES20.glUniform1f(modeLocation,mode.toFloat())
        GLES20.glUniform1f(presetLocation,preset.toFloat())
        GLES20.glUniform1fv(bandsLocation,48,values,0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4)
        GLES20.glDisableVertexAttribArray(a)
    }

    private fun linkProgram(vertexSource:String, fragmentSource:String):Int {
        fun compile(type:Int,source:String):Int {
            val shader=GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader,source); GLES20.glCompileShader(shader)
            val status=IntArray(1); GLES20.glGetShaderiv(shader,GLES20.GL_COMPILE_STATUS,status,0)
            if(status[0]==0){ val log=GLES20.glGetShaderInfoLog(shader); GLES20.glDeleteShader(shader); throw IllegalStateException(log) }
            return shader
        }
        val vs=compile(GLES20.GL_VERTEX_SHADER,vertexSource)
        val fs=compile(GLES20.GL_FRAGMENT_SHADER,fragmentSource)
        val p=GLES20.glCreateProgram()
        GLES20.glAttachShader(p,vs); GLES20.glAttachShader(p,fs); GLES20.glLinkProgram(p)
        val status=IntArray(1); GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,status,0)
        GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
        if(status[0]==0) throw IllegalStateException(GLES20.glGetProgramInfoLog(p))
        return p
    }
}
