package home.station;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.SystemClock;
import android.util.Log;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * The view through the window: a star field and one slowly turning body, drawn live from its texture map.
 * Everything is laid out in 1920x1080 pixels with y pointing down, whatever the surface's real size.
 */
final class PlanetView extends GLSurfaceView implements GLSurfaceView.Renderer {
    private static final String TAG = "StationHome";
    private static final float W = 1920, H = 1080, CENTER_X = 960;
    private static final int LON = 128, LAT = 64, RING_STEPS = 160, STARS = 520;
    private static final float RING_INNER = 1.24f, RING_OUTER = 2.27f;
    private static final float FADE_SECONDS = 1.4f;
    private static final long FRAME_MS = 33;

    private static final String SPHERE_VS = ""
            + "uniform mat4 uMvp; uniform mat4 uRot; attribute vec3 aPos; attribute vec2 aUv;"
            + "varying vec2 vUv; varying vec3 vN;"
            + "void main(){ vN=(uRot*vec4(aPos,0.0)).xyz; vUv=aUv; gl_Position=uMvp*vec4(aPos,1.0); }";
    private static final String SPHERE_FS = ""
            + "precision mediump float; uniform sampler2D uTex; uniform vec3 uLight; uniform float uEmissive;"
            + "uniform float uFade; varying vec2 vUv; varying vec3 vN;"
            + "void main(){ vec3 n=normalize(vN); vec3 c=texture2D(uTex,vUv).rgb;"
            + " float l=max(dot(n,uLight),0.0);"
            + " float lit=mix(0.03+0.97*pow(l,0.75), 0.62+0.38*n.z, uEmissive);"
            + " gl_FragColor=vec4(c*(lit*smoothstep(0.0,0.10,n.z)*uFade),1.0); }";
    private static final String RING_FS = ""
            + "precision mediump float; uniform sampler2D uTex; uniform float uFade; varying vec2 vUv;"
            + "void main(){ gl_FragColor=texture2D(uTex,vUv)*(0.92*uFade); }";
    private static final String GLOW_VS = ""
            + "uniform mat4 uProj; uniform vec2 uCenter; uniform float uRadius; uniform float uExtent;"
            + "attribute vec2 aPos; varying vec2 vP;"
            + "void main(){ vP=aPos*uExtent; gl_Position=uProj*vec4(uCenter+vP*uRadius,0.0,1.0); }";
    private static final String GLOW_FS = ""
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n"
            + "uniform vec3 uColor; uniform float uStrength; uniform float uWidth; varying vec2 vP;"
            + "void main(){ float r=length(vP);"
            + " float g = r>1.0 ? exp(-(r-1.0)/uWidth) : exp(-(1.0-r)/(uWidth*0.45));"
            + " gl_FragColor=vec4(uColor*(g*uStrength),1.0); }";
    private static final String STAR_VS = ""
            + "uniform mat4 uProj; uniform float uScale; attribute vec4 aStar; varying float vA;"
            + "void main(){ vA=aStar.w; gl_PointSize=aStar.z*uScale; gl_Position=uProj*vec4(aStar.xy,0.0,1.0); }";
    private static final String STAR_FS = ""
            + "precision mediump float; varying float vA;"
            + "void main(){ float d=length(gl_PointCoord-vec2(0.5));"
            + " gl_FragColor=vec4(vec3(0.86,0.92,1.0)*(vA*smoothstep(0.5,0.1,d)),1.0); }";

    private volatile Body target;
    private Body current;
    private float fade;
    private long lastFrame;

    private int sphereProgram, ringProgram, glowProgram, starProgram;
    private int bodyTexture, ringTexture, maxTexture;
    private FloatBuffer sphere, ring, quad, stars;
    private ShortBuffer sphereIndex;
    private float scale = 1;
    private final float[] proj = new float[16], model = new float[16], rot = new float[16], mvp = new float[16];
    private final float[] light = normalized(-0.38f, -0.72f, 0.58f);

    PlanetView(Context context) {
        super(context);
        setEGLContextClientVersion(2);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
    }

    /** Fades the current body out and this one in. Safe from any thread. */
    void show(Body body) {
        target = body;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        sphereProgram = program(SPHERE_VS, SPHERE_FS);
        ringProgram = program(SPHERE_VS, RING_FS);
        glowProgram = program(GLOW_VS, GLOW_FS);
        starProgram = program(STAR_VS, STAR_FS);
        buildSphere();
        buildRing();
        quad = floats(new float[] {-1, -1, 1, -1, -1, 1, 1, 1});
        buildStars();
        int[] max = new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, max, 0);
        maxTexture = max[0];
        // A new context has none of the old textures: load the body again.
        current = null;
        bodyTexture = ringTexture = 0;
        fade = 0;
        GLES20.glClearColor(0.006f, 0.008f, 0.02f, 1);
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        scale = width / W;
        Matrix.orthoM(proj, 0, 0, W, H, 0, -4000, 4000);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = SystemClock.elapsedRealtime();
        float dt = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1000f, 0.1f);
        lastFrame = now;

        Body wanted = target;
        if (wanted != current) {
            fade -= dt / FADE_SECONDS;
            if (fade <= 0) {
                fade = 0;
                load(wanted);
                current = wanted;
                lastFrame = SystemClock.elapsedRealtime();
            }
        } else if (fade < 1) {
            fade = Math.min(1, fade + dt / FADE_SECONDS);
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        drawStars();
        if (current != null && bodyTexture != 0) {
            float spin = (now % (long) (current.period * 1000)) / (current.period * 1000) * 360f;
            drawSphere(current, spin);
            if (current.rings && ringTexture != 0) drawRing();
            if (current.glowStrength > 0) drawGlow(current);
        }

        // Half the panel's refresh rate is plenty for a turn this slow, and leaves the TV's GPU idle.
        long spare = FRAME_MS - (SystemClock.elapsedRealtime() - now);
        if (spare > 0) SystemClock.sleep(spare);
    }

    private void drawStars() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        GLES20.glUseProgram(starProgram);
        GLES20.glUniformMatrix4fv(uniform(starProgram, "uProj"), 1, false, proj, 0);
        GLES20.glUniform1f(uniform(starProgram, "uScale"), scale);
        int a = GLES20.glGetAttribLocation(starProgram, "aStar");
        stars.position(0);
        GLES20.glEnableVertexAttribArray(a);
        GLES20.glVertexAttribPointer(a, 4, GLES20.GL_FLOAT, false, 0, stars);
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, STARS);
        GLES20.glDisableVertexAttribArray(a);
    }

    private void drawSphere(Body b, float spin) {
        Matrix.setIdentityM(rot, 0);
        Matrix.rotateM(rot, 0, b.roll, 0, 0, 1);
        Matrix.rotateM(rot, 0, b.tip, 1, 0, 0);
        System.arraycopy(rot, 0, model, 0, 16);          // the ring plane leans with the axis but does not spin
        Matrix.rotateM(rot, 0, spin, 0, 1, 0);
        setMvp(b, rot);

        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(sphereProgram);
        GLES20.glUniformMatrix4fv(uniform(sphereProgram, "uMvp"), 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uniform(sphereProgram, "uRot"), 1, false, rot, 0);
        GLES20.glUniform3fv(uniform(sphereProgram, "uLight"), 1, light, 0);
        GLES20.glUniform1f(uniform(sphereProgram, "uEmissive"), b.emissive ? 1 : 0);
        GLES20.glUniform1f(uniform(sphereProgram, "uFade"), fade);
        bind(sphereProgram, bodyTexture, sphere);
        sphereIndex.position(0);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, sphereIndex.capacity(), GLES20.GL_UNSIGNED_SHORT, sphereIndex);
    }

    private void drawRing() {
        setMvp(current, model);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);   // bitmaps upload premultiplied
        GLES20.glDepthMask(false);
        GLES20.glUseProgram(ringProgram);
        GLES20.glUniformMatrix4fv(uniform(ringProgram, "uMvp"), 1, false, mvp, 0);
        GLES20.glUniform1f(uniform(ringProgram, "uFade"), fade);
        bind(ringProgram, ringTexture, ring);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, (RING_STEPS + 1) * 2);
        GLES20.glDepthMask(true);
    }

    private void drawGlow(Body b) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
        GLES20.glUseProgram(glowProgram);
        GLES20.glUniformMatrix4fv(uniform(glowProgram, "uProj"), 1, false, proj, 0);
        GLES20.glUniform2f(uniform(glowProgram, "uCenter"), CENTER_X, b.centerY);
        GLES20.glUniform1f(uniform(glowProgram, "uRadius"), b.radius);
        GLES20.glUniform1f(uniform(glowProgram, "uExtent"), 1 + b.glowWidth * 7);
        GLES20.glUniform3fv(uniform(glowProgram, "uColor"), 1, b.glow, 0);
        GLES20.glUniform1f(uniform(glowProgram, "uStrength"), b.glowStrength * fade);
        GLES20.glUniform1f(uniform(glowProgram, "uWidth"), b.glowWidth);
        int a = GLES20.glGetAttribLocation(glowProgram, "aPos");
        quad.position(0);
        GLES20.glEnableVertexAttribArray(a);
        GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(a);
    }

    private void setMvp(Body b, float[] rotation) {
        float[] m = new float[16];
        Matrix.setIdentityM(m, 0);
        Matrix.translateM(m, 0, CENTER_X, b.centerY, 0);
        Matrix.scaleM(m, 0, b.radius, b.radius, b.radius);
        Matrix.multiplyMM(mvp, 0, m, 0, rotation, 0);
        Matrix.multiplyMM(m, 0, proj, 0, mvp, 0);
        System.arraycopy(m, 0, mvp, 0, 16);
    }

    /** Binds a texture and an interleaved x,y,z,u,v buffer to a program that uses SPHERE_VS. */
    private void bind(int program, int texture, FloatBuffer vertices) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(uniform(program, "uTex"), 0);
        int pos = GLES20.glGetAttribLocation(program, "aPos"), uv = GLES20.glGetAttribLocation(program, "aUv");
        vertices.position(0);
        GLES20.glEnableVertexAttribArray(pos);
        GLES20.glVertexAttribPointer(pos, 3, GLES20.GL_FLOAT, false, 20, vertices);
        vertices.position(3);
        GLES20.glEnableVertexAttribArray(uv);
        GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 20, vertices);
    }

    private void load(Body b) {
        int[] old = {bodyTexture, ringTexture};
        GLES20.glDeleteTextures(2, old, 0);
        bodyTexture = ringTexture = 0;
        if (b == null) return;
        bodyTexture = texture(b.asset(), true);
        if (b.rings) ringTexture = texture("bodies/saturn_ring.png", false);
    }

    private int texture(String asset, boolean wrap) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = maxTexture >= 4096 ? 1 : 2;
        try (InputStream in = getContext().getAssets().open(asset)) {
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
            int[] id = new int[1];
            GLES20.glGenTextures(1, id, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
            bitmap.recycle();
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S,
                    wrap ? GLES20.GL_REPEAT : GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            return id[0];
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "could not load " + asset, e);
            return 0;
        }
    }

    /** Unit sphere, north toward -y (up on screen), u running east so the map reads the right way round. */
    private void buildSphere() {
        float[] v = new float[(LAT + 1) * (LON + 1) * 5];
        int n = 0;
        for (int i = 0; i <= LAT; i++) {
            double theta = Math.PI / 2 - Math.PI * i / LAT;
            for (int j = 0; j <= LON; j++) {
                double phi = (j / (double) LON - 0.5) * 2 * Math.PI;
                v[n++] = (float) (Math.cos(theta) * Math.sin(phi));
                v[n++] = (float) -Math.sin(theta);
                v[n++] = (float) (Math.cos(theta) * Math.cos(phi));
                v[n++] = j / (float) LON;
                v[n++] = i / (float) LAT;
            }
        }
        sphere = floats(v);
        short[] index = new short[LAT * LON * 6];
        n = 0;
        for (int i = 0; i < LAT; i++) {
            for (int j = 0; j < LON; j++) {
                int a = i * (LON + 1) + j, b = a + LON + 1;
                index[n++] = (short) a;
                index[n++] = (short) b;
                index[n++] = (short) (a + 1);
                index[n++] = (short) (a + 1);
                index[n++] = (short) b;
                index[n++] = (short) (b + 1);
            }
        }
        sphereIndex = ByteBuffer.allocateDirect(index.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        sphereIndex.put(index).position(0);
    }

    /** A flat annulus in the equatorial plane; the texture's u runs from the inner edge to the outer. */
    private void buildRing() {
        float[] v = new float[(RING_STEPS + 1) * 2 * 5];
        int n = 0;
        for (int i = 0; i <= RING_STEPS; i++) {
            double a = 2 * Math.PI * i / RING_STEPS;
            float x = (float) Math.cos(a), z = (float) Math.sin(a);
            for (int edge = 0; edge < 2; edge++) {
                float r = edge == 0 ? RING_INNER : RING_OUTER;
                v[n++] = x * r;
                v[n++] = 0;
                v[n++] = z * r;
                v[n++] = edge;
                v[n++] = 0.5f;
            }
        }
        ring = floats(v);
    }

    private void buildStars() {
        Random random = new Random(42);
        float[] v = new float[STARS * 4];
        for (int i = 0; i < STARS; i++) {
            float bright = (float) Math.pow(random.nextFloat(), 3.2);
            v[i * 4] = random.nextFloat() * W;
            v[i * 4 + 1] = random.nextFloat() * H;
            v[i * 4 + 2] = 2.0f + bright * 4.5f;
            v[i * 4 + 3] = 0.22f + bright * 0.78f;
        }
        stars = floats(v);
    }

    private static FloatBuffer floats(float[] values) {
        FloatBuffer buffer = ByteBuffer.allocateDirect(values.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        buffer.put(values).position(0);
        return buffer;
    }

    private static float[] normalized(float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / length, y / length, z / length};
    }

    private static int uniform(int program, String name) {
        return GLES20.glGetUniformLocation(program, name);
    }

    private static int program(String vertex, String fragment) {
        int program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, vertex));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fragment));
        GLES20.glLinkProgram(program);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) Log.e(TAG, "link failed: " + GLES20.glGetProgramInfoLog(program));
        return program;
    }

    private static int shader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) Log.e(TAG, "compile failed: " + GLES20.glGetShaderInfoLog(shader));
        return shader;
    }
}
