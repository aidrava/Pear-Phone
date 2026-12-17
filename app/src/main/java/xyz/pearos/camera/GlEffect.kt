package xyz.pearos.camera

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executor

/** One fragment shader (Params.shader) applied to the camera stream; used for both PREVIEW and IMAGE_CAPTURE effects. */
class GlEffect : SurfaceProcessor {
    private val thread = HandlerThread("pear-gl").apply { start() }
    private val handler = Handler(thread.looper)
    private val exec = Executor { handler.post(it) }
    private var dpy = EGL14.EGL_NO_DISPLAY
    private var ctx = EGL14.EGL_NO_CONTEXT
    private var cfg: EGLConfig? = null
    private var pbuf = EGL14.EGL_NO_SURFACE
    private var prog = 0
    private class Pipe(val tex: Int, val st: SurfaceTexture) { val outs = HashMap<SurfaceOutput, EGLSurface>() }
    private val pipes = ArrayList<Pipe>()
    private val tm = FloatArray(16); private val om = FloatArray(16)
    private var snap: ((Bitmap) -> Unit)? = null
    /** One small unfiltered square frame, for the filter previews. */
    fun sample(f: (Bitmap) -> Unit) { handler.post { snap = f } }

    private fun init() {
        if (ctx != EGL14.EGL_NO_CONTEXT) return
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        EGL14.eglInitialize(dpy, IntArray(2), 0, IntArray(2), 1)
        val c = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, c, 0, 1, IntArray(1), 0)
        cfg = c[0]
        ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        pbuf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ctx)
        prog = GLES20.glCreateProgram()
        for ((t, s) in listOf(GLES20.GL_VERTEX_SHADER to VS, GLES20.GL_FRAGMENT_SHADER to FS)) {
            val sh = GLES20.glCreateShader(t); GLES20.glShaderSource(sh, s); GLES20.glCompileShader(sh); GLES20.glAttachShader(prog, sh)
        }
        GLES20.glLinkProgram(prog)
    }

    override fun onInputSurface(request: SurfaceRequest) {
        exec.execute {
            init()
            val t = IntArray(1); GLES20.glGenTextures(1, t, 0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, t[0])
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            val s = SurfaceTexture(t[0]).apply { setDefaultBufferSize(request.resolution.width, request.resolution.height) }
            val p = Pipe(t[0], s); pipes.add(p)
            android.util.Log.i("PearCamera", "in ${request.resolution}")
            val surf = Surface(s)
            s.setOnFrameAvailableListener({ draw(p) }, handler)
            request.provideSurface(surf, exec) { pipes.remove(p); s.release(); surf.release() }
        }
    }

    override fun onOutputSurface(output: SurfaceOutput) {
        exec.execute {
            init()
            android.util.Log.i("PearCamera", "out ${output.targets} ${output.size}")
            val p = pipes.lastOrNull() ?: return@execute
            val surf = output.getSurface(exec) {
                p.outs.remove(output)?.let { EGL14.eglDestroySurface(dpy, it) }
                output.close()
            }
            p.outs[output] = EGL14.eglCreateWindowSurface(dpy, cfg, surf, intArrayOf(EGL14.EGL_NONE), 0)
        }
    }

    private fun draw(p: Pipe) {
        val s = p.st
        if (p !in pipes) return
        EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ctx)
        s.updateTexImage(); s.getTransformMatrix(tm)
        val look = Params.look()
        snap?.let { f -> snap = null
            val o = p.outs.keys.firstOrNull(); if (o != null) { o.updateTransformMatrix(om, tm); val n = 160; val k = n * maxOf(o.size.width, o.size.height) / minOf(o.size.width, o.size.height); val tall = o.size.height >= o.size.width
                val es = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, n, EGL14.EGL_HEIGHT, n, EGL14.EGL_NONE), 0); EGL14.eglMakeCurrent(dpy, es, es, ctx)
                val w = if (tall) n else k; val h = if (tall) k else n; GLES20.glViewport((n - w) / 2, (n - h) / 2, w, h); paint(prog, Params.look(0, 0, false), om, w, h, 0f)
                val buf = ByteBuffer.allocateDirect(n * n * 4).order(ByteOrder.nativeOrder()); GLES20.glReadPixels(0, 0, n, n, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
                val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(buf) }
                EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ctx); EGL14.eglDestroySurface(dpy, es)
                f(Bitmap.createBitmap(b, 0, 0, n, n, android.graphics.Matrix().apply { postScale(1f, -1f) }, false)) } }
        for ((o, es) in p.outs) {
            EGL14.eglMakeCurrent(dpy, es, es, ctx)
            o.updateTransformMatrix(om, tm)
            GLES20.glViewport(0, 0, o.size.width, o.size.height)
            paint(prog, look, om, o.size.width, o.size.height, (s.timestamp / 33_000_000 % 97).toFloat())
            EGLExt.eglPresentationTimeANDROID(dpy, es, s.timestamp)
            EGL14.eglSwapBuffers(dpy, es)
        }
    }

    companion object {
        const val VS = "attribute vec2 p;uniform mat4 m;varying vec2 t;varying vec2 q;void main(){gl_Position=vec4(p,0.,1.);q=p;t=(m*vec4(p*.5+.5,0.,1.)).xy;}"
        /** [b]: highlights, shadows, fade, tint. [k]: sharpness, grain, split tone, grain seed. */
        const val FS = "#extension GL_OES_EGL_image_external : require\nprecision highp float;varying vec2 t;varying vec2 q;" +
            "uniform samplerExternalOES s;uniform vec4 a;uniform vec4 b;uniform vec4 k;uniform float w;uniform mat3 h;uniform vec2 px;" +
            "float rnd(vec2 n){return fract(sin(dot(n,vec2(12.9898,78.233))+k.w)*43758.5453);}" +
            "void main(){vec3 o=texture2D(s,t).rgb;" +
            "if(k.x>0.){vec3 n=(texture2D(s,t+vec2(px.x,0.)).rgb+texture2D(s,t-vec2(px.x,0.)).rgb+texture2D(s,t+vec2(0.,px.y)).rgb+texture2D(s,t-vec2(0.,px.y)).rgb)*.25;o+=(o-n)*k.x*2.5;}" +
            "vec3 c=h*o+a.x;float g=clamp(dot(c,vec3(.299,.587,.114)),0.,1.);c+=1.7*g*(1.-g)*(b.x*g+b.y*(1.-g));" +
            "c=(c-.5)*a.y+.5;float l=dot(c,vec3(.299,.587,.114));c=mix(vec3(l),c,a.z);" +
            "c+=vec3(.08,0.,-.08)*w+vec3(.05,-.05,.05)*b.w+k.z*mix(vec3(-.07,.02,.07),vec3(.08,.01,-.07),clamp(l,0.,1.));" +
            "c=mix(c,c*.78+.13,b.z);c*=1.-a.w*smoothstep(.5,1.5,length(q));c+=(rnd(floor(q*520.))-.5)*.2*k.y;gl_FragColor=vec4(clamp(c,0.,1.),1.);}"
        private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0) }

        /** Draws the bound texture through the shader into the current surface. */
        fun paint(prog: Int, l: Look, m: FloatArray, w: Int, h: Int, seed: Float) {
            fun at(n: String) = GLES20.glGetUniformLocation(prog, n)
            val v = l.v
            GLES20.glUseProgram(prog); GLES20.glUniformMatrix4fv(at("m"), 1, false, m, 0); GLES20.glUniformMatrix3fv(at("h"), 1, false, l.hue, 0)
            GLES20.glUniform4f(at("a"), v[0], v[1], v[2], v[3]); GLES20.glUniform1f(at("w"), v[4]); GLES20.glUniform4f(at("b"), v[5], v[6], v[7], v[8]); GLES20.glUniform4f(at("k"), v[9], v[10], v[11], seed)
            GLES20.glUniform2f(at("px"), 1f / w, 1f / h); val ap = GLES20.glGetAttribLocation(prog, "p")
            GLES20.glEnableVertexAttribArray(ap); GLES20.glVertexAttribPointer(ap, 2, GLES20.GL_FLOAT, false, 8, quad.duplicate()); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }
    }
}

/** Offscreen render of a bitmap through the same shader (sampler2D variant) for the saved photo. */
object PhotoGl {
    /** Full-resolution pass; downscales only if the bitmap exceeds GL_MAX_TEXTURE_SIZE. Recycles [src]. */
    @Synchronized fun apply(src0: Bitmap, look: Look = Params.look()): Bitmap {
        val mt = IntArray(1)
        var src = src0
        val w0 = src.width; val h0 = src.height
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); EGL14.eglInitialize(dpy, IntArray(2), 0, IntArray(2), 1)
        val c = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(dpy, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE), 0, c, 0, 1, IntArray(1), 0)
        val ctx = EGL14.eglCreateContext(dpy, c[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val s0 = EGL14.eglCreatePbufferSurface(dpy, c[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, s0, s0, ctx)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, mt, 0)
        if (maxOf(w0, h0) > mt[0]) { val k = mt[0].toFloat() / maxOf(w0, h0); src = Bitmap.createScaledBitmap(src0, (w0 * k).toInt(), (h0 * k).toInt(), true); android.util.Log.w("PearCamera", "downscaled to ${src.width}x${src.height} (max tex ${mt[0]})") }
        val w = src.width; val h = src.height
        EGL14.eglDestroySurface(dpy, s0)
        val sf = EGL14.eglCreatePbufferSurface(dpy, c[0], intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, sf, sf, ctx)
        val prog = GLES20.glCreateProgram()
        for ((t, s) in listOf(GLES20.GL_VERTEX_SHADER to GlEffect.VS, GLES20.GL_FRAGMENT_SHADER to GlEffect.FS.replace("#extension GL_OES_EGL_image_external : require\n", "").replace("samplerExternalOES", "sampler2D"))) {
            val sh = GLES20.glCreateShader(t); GLES20.glShaderSource(sh, s); GLES20.glCompileShader(sh); GLES20.glAttachShader(prog, sh)
        }
        GLES20.glLinkProgram(prog); GLES20.glUseProgram(prog)
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, src, 0)
        if (src !== src0) src.recycle(); src0.recycle()
        val id = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
        GLES20.glViewport(0, 0, w, h); GlEffect.paint(prog, look, id, w, h, 7f)
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(buf) }
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, sf); EGL14.eglDestroyContext(dpy, ctx)
        return out
    }
}
