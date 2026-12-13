package dev.calamidade_awakening;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.ZipFile;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.*;
import static org.lwjgl.opengl.GL13.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;

/** Optional hidden-window OpenGL test. Synthetic scene only; no Minecraft launch or FPS claims. */
public final class ImpactShaderCheck {
    private static final int W=640,H=360;
    private static final String ROOT="src/main/resources/assets/calamidade_awakening/shaders/fx/";
    private static final Matrix4f PROJ=new Matrix4f().perspective((float)Math.toRadians(70),(float)W/H,.1f,100f);
    private static int scene,depth,rows,output,framebuffer,vao,aux;
    private static byte[] original;

    public static void main(String[] args) throws Exception {
        if(!glfwInit()) throw new IllegalStateException("GLFW initialization failed");
        glfwWindowHint(GLFW_VISIBLE,GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long window=glfwCreateWindow(W,H,"Calamidade shader checks",0,0);
        if(window==0){glfwTerminate();throw new IllegalStateException("OpenGL context unavailable");}
        try {
            glfwMakeContextCurrent(window);GL.createCapabilities();
            System.out.println("GL renderer: "+glGetString(GL_RENDERER));
            String common,fallback;
            try(var jar=new ZipFile("libs/rimulib-1.3.0-neoforge.jar")){
                common=new String(jar.getInputStream(jar.getEntry("assets/rimulib/shaders/fx/common.glsl")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                fallback=new String(jar.getInputStream(jar.getEntry("assets/rimulib/shaders/fx/composite.fsh")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            }
            init();
            int baseline=program(common+fallback);
            int composite=program(common+Files.readString(Path.of(ROOT+"composite.fsh")));
            int nativeFx=program(common+Files.readString(Path.of(ROOT+"native_screen.fsh")));
            String core = Files.readString(Path.of(ROOT+"../core/impact_grade.fsh")).replace(
                "#moj_import <calamidade_awakening:calamidade_common.glsl>",
                Files.readString(Path.of(ROOT+"../include/calamidade_common.glsl")));
            String fx = Files.readString(Path.of(ROOT+"native_screen.fsh"));
            require(core.contains(fx.substring(fx.indexOf("vec3 grade("), fx.indexOf("void main()")).strip()),
                "shared grade formula");
            int pilot=program(core);
            int history=program(common+Files.readString(Path.of(ROOT+"afterimage.fsh")));
            program(common+Files.readString(Path.of(ROOT+"composite_wake.fsh")));
            byte[] copy=render(baseline,()->{});
            require(diff(original,copy)==0,"fallback copy");
            require(diff(copy,render(composite,()->{}))==0,"inactive compositor identity");
            for(String effect:new String[]{"Bloom","Desaturate","Aberration","ZoomBlur","Shake"}){
                require(diff(copy,render(composite,()->f(composite,effect,.8f)))>1000,effect+" visible");
                f(composite,effect,0);
            }
            for(int i=0;i<2;i++){
                final int mode=i;
                require(diff(copy,render(composite,()->v4(composite,mode==0?"Flash":"Vignette",.9f,.2f,.1f,.7f)))>1000,"color request");
                v4(composite,mode==0?"Flash":"Vignette",0,0,0,0);
            }
            require(diff(copy,render(composite,()->v4(composite,"Grade",.8f,.6f,0,0)))>1000,"contrast/grain");
            v4(composite,"Grade",0,0,0,0);
            require(diff(copy,render(history,()->{bind(history,"CaPrevious",aux,3);f(history,"CaHistoryWeight",.5f);}))>1000,"history");
            float[] data=new float[11*4*16];
            setRow(data,0,0,2,2,.45f,.9f); // sphere radius 2
            setRow(data,0,1,0,0,-8,2); // radial mode
            setRow(data,0,2,0,0,-8,0);
            setRow(data,0,3,1,0,3,0);
            uploadRows(data);
            setDepth(-2);
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,1,0,2)))==0,"opaque foreground unaffected");
            setDepth(-20);
            byte[] warp=render(nativeFx,()->nativeUniforms(nativeFx,1,0,2));
            require(diff(copy,warp)>100,"background distortion visible");
            setRow(data,0,1,1.5f,0,-8,2);
            uploadRows(data);
            require(diff(warp,render(nativeFx,()->nativeUniforms(nativeFx,1,0,2)))>100,"moving region");
            setRow(data,0,0,4,1.5f,.35f,.8f);
            setRow(data,0,1,-3,0,-8,1);
            setRow(data,0,2,3,0,-8,1);
            uploadRows(data);
            setDepth(-2);
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,1,0,2)))==0,"segment foreground unaffected");
            setDepth(-20);
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,1,0,2)))>100,"segment visible");
            // Two overlapping native grades, including the most intense style.
            Arrays.fill(data,0);
            setRow(data,0,0,0,1,.1f,1);setRow(data,0,1,.5f,.5f,0,2);
            setRow(data,0,3,0,0,0,1);setRow(data,0,4,1,1,1,1);
            setRow(data,0,7,.5f,0,.8f,0);setRow(data,0,8,.5f,.5f,0,4);
            setRow(data,0,9,.1f,0,1,0);
            setRow(data,1,0,1,.3f,.15f,.6f);setRow(data,1,1,.5f,.5f,0,2);
            setRow(data,1,3,.1f,0,.3f,1);setRow(data,1,4,0,1,1,1);
            setRow(data,1,7,.45f,.02f,0,0);setRow(data,1,9,0,0,1,0);
            uploadRows(data);
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,0,2,2)))>1000,"palette overlap");
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,0,0,2)))==0,"no native entries");
            byte[] reference=render(nativeFx,()->nativeUniforms(nativeFx,0,2,2));
            byte[] result=render(pilot,()->pilotUniforms(pilot,2));
            int different=diff(reference,result);
            System.out.println("Native grades: "+different+" / "+(W*H)+" pixels differ by >1 RGB level");
            require(diff(copy,result)>1000,"native grades visible");
            require(diff(copy,render(pilot,()->pilotUniforms(pilot,0)))==0,"native idle identity");
            float[] overlap = data.clone();
            for (int mask=0; mask<3; mask++) {
                setRow(data,0,8,(mask&1)*.5f,(mask>>1)*.5f,0,4);
                uploadRows(data);
                int changed=diff(render(nativeFx,()->nativeUniforms(nativeFx,0,2,2)),
                    render(pilot,()->pilotUniforms(pilot,2)));
                if (mask < 2) require(changed == 0, "grade parity, halftone " + (mask == 1));
                System.out.println("Native pattern "+mask+" differs at "+changed+" pixels");
            }
            Arrays.fill(data,0);
            setRow(data,0,0,0,1,.1f,.75f);
            setRow(data,0,1,.5f,.5f,0,1);
            setRow(data,0,3,.3f,.7f,.9f,1);
            setRow(data,0,9,0,0,1,0);
            uploadRows(data);
            require(diff(render(nativeFx,()->nativeUniforms(nativeFx,0,1,2)),
                render(pilot,()->pilotUniforms(pilot,1)))==0,"flat grade parity");
            uploadRows(overlap);
            // Short, isolated shader timings: CPU wall including glFinish, not game frametime.
            System.out.printf(java.util.Locale.ROOT,"copy %.3f ms / composite idle %.3f ms / 2 grades %.3f ms%n",
                benchmark(baseline,()->{}),benchmark(composite,()->{}),
                benchmark(nativeFx,()->nativeUniforms(nativeFx,0,2,2)));
            Arrays.fill(data,0);
            for(int i=0;i<8;i++){
                setRow(data,i,0,2,2,.4f,.35f);
                setRow(data,i,1,(i-3.5f)*.7f,0,-8,i%8);
                setRow(data,i,2,(i-3.5f)*.7f,0,-8,1);
                setRow(data,i,3,1,0,3,.2f);
                setRow(data,i,4,.25f,.1f,0,0);
            }
            uploadRows(data);
            require(diff(copy,render(nativeFx,()->nativeUniforms(nativeFx,8,0,2)))>100,"8 overlapping distortions");
            System.out.printf(java.util.Locale.ROOT,"8 overlapping distortions %.3f ms (synthetic)%n",
                benchmark(nativeFx,()->nativeUniforms(nativeFx,8,0,2)));
            System.out.println("ImpactShaderCheck: PASS");
        } finally { glfwDestroyWindow(window);glfwTerminate(); }
    }
    private static int program(String fragment) {
        int vert=shader(GL_VERTEX_SHADER,"#version 150\nout vec2 texCoord; void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);texCoord=p;gl_Position=vec4(p*2.0-1.0,0,1);}");
        int frag=shader(GL_FRAGMENT_SHADER,fragment);int p=glCreateProgram();
        glAttachShader(p,vert);glAttachShader(p,frag);glBindFragDataLocation(p,0,"fragColor");
        glLinkProgram(p);if(glGetProgrami(p,GL_LINK_STATUS)==0)throw new AssertionError(glGetProgramInfoLog(p));
        glDeleteShader(vert);glDeleteShader(frag);return p;
    }
    private static int shader(int type,String source) {
        int id=glCreateShader(type);glShaderSource(id,source);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0)throw new AssertionError(glGetShaderInfoLog(id));return id;
    }
    private static int texture(int internal,int w,int h,int format,int type,ByteBuffer buf) {
        int id=glGenTextures();glBindTexture(GL_TEXTURE_2D,id);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D,0,internal,w,h,0,format,type,buf);return id;
    }
    private static void init() {
        ByteBuffer pixels=BufferUtils.createByteBuffer(W*H*4), bright=BufferUtils.createByteBuffer(W*H*4);
        original=new byte[W*H*4];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int checker=((x/8+y/8)%2)*90;
            pixels.put((byte)(30+x*110/W+checker)).put((byte)(40+y*90/H+checker)).put((byte)(30+checker)).put((byte)255);
            bright.put((byte)60).put((byte)30).put((byte)100).put((byte)255);
        }
        pixels.flip();bright.flip();pixels.get(original);pixels.rewind();
        scene=texture(GL_RGBA8,W,H,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        aux=texture(GL_RGBA8,W,H,GL_RGBA,GL_UNSIGNED_BYTE,bright);
        depth=texture(GL_R32F,W,H,GL_RED,GL_FLOAT,null);
        rows=texture(GL_RGBA32F,11,16,GL_RGBA,GL_FLOAT,null);
        output=texture(GL_RGBA8,W,H,GL_RGBA,GL_UNSIGNED_BYTE,null);
        framebuffer=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,output,0);
        require(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"framebuffer");
        vao=glGenVertexArrays();glBindVertexArray(vao);glViewport(0,0,W,H);glDisable(GL_DEPTH_TEST);
    }
    private static void setDepth(float z) {
        Vector4f v=PROJ.transform(new Vector4f(0,0,z,1));float d=(v.z/v.w+1)*.5f;
        FloatBuffer buffer=BufferUtils.createFloatBuffer(W*H);
        for(int i=0;i<W*H;i++)buffer.put(d);
        buffer.flip();glBindTexture(GL_TEXTURE_2D,depth);
        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,W,H,GL_RED,GL_FLOAT,buffer);
    }
    private static void setRow(float[] data,int row,int texel,float a,float b,float c,float d) {
        int i=(row*11+texel)*4;data[i]=a;data[i+1]=b;data[i+2]=c;data[i+3]=d;
    }
    private static void uploadRows(float[] data) {
        FloatBuffer buffer=BufferUtils.createFloatBuffer(data.length);buffer.put(data).flip();
        glBindTexture(GL_TEXTURE_2D,rows);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,11,16,GL_RGBA,GL_FLOAT,buffer);
    }
    private static void pilotUniforms(int p,int count) {
        bind(p,"Sampler0",scene,0);bind(p,"Sampler1",rows,1);v4(p,"CaScreenInfo",0,count,2,0);
    }
    private static void nativeUniforms(int p,int d,int i,int quality) {
        bind(p,"CaScreenData",rows,3);v4(p,"CaScreenInfo",d,i,quality,d>0?1:0);
    }
    private static void bind(int p,String name,int texture,int unit) {
        glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(glGetUniformLocation(p,name),unit);
    }
    private static void f(int p,String key,float value){glUniform1f(glGetUniformLocation(p,key),value);}
    private static void v4(int p,String key,float a,float b,float c,float d){glUniform4f(glGetUniformLocation(p,key),a,b,c,d);}
    private static void matrix(int p,String name,Matrix4f m){
        FloatBuffer b=BufferUtils.createFloatBuffer(16);m.get(b);glUniformMatrix4fv(glGetUniformLocation(p,name),false,b);
    }
    private static void begin(int p,Runnable params) {
        glUseProgram(p);
        bind(p,"DiffuseSampler",scene,0);bind(p,"DepthSampler",depth,1);bind(p,"AuxSampler",aux,2);
        bind(p,"SceneSampler",scene,4);bind(p,"SceneLowSampler",scene,5);
        glUniform2f(glGetUniformLocation(p,"OutSize"),W,H);f(p,"GTime",.37f);
        matrix(p,"InvProj",new Matrix4f(PROJ).invert());matrix(p,"InvView",new Matrix4f());matrix(p,"ViewProj",PROJ);
        params.run();glDrawArrays(GL_TRIANGLES,0,3);
    }
    private static byte[] render(int p,Runnable params) {
        begin(p,params);ByteBuffer b=BufferUtils.createByteBuffer(W*H*4);
        glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,b);byte[] out=new byte[b.remaining()];b.get(out);return out;
    }
    private static double benchmark(int p,Runnable params) {
        for(int i=0;i<4;i++)begin(p,params);glFinish();
        long begin=System.nanoTime();for(int i=0;i<20;i++)begin(p,params);glFinish();
        return (System.nanoTime()-begin)/20e6;
    }
    private static int diff(byte[] a,byte[] b) {
        int count=0;for(int i=0;i<a.length;i+=4)if(Math.abs((a[i]&255)-(b[i]&255))>1||Math.abs((a[i+1]&255)-(b[i+1]&255))>1||Math.abs((a[i+2]&255)-(b[i+2]&255))>1)count++;return count;
    }
    private static void require(boolean condition,String label){if(!condition)throw new AssertionError(label);System.out.println("PASS "+label);}
}
