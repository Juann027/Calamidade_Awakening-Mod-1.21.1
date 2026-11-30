package example.vfxsample.impact;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.calamidade_awakening.api.v1.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static dev.calamidade_awakening.api.v1.Timeline.keyframe;

/** Impact & Distortion Laboratory: independent styles, moving anchors and one native cinematic composition. */
public final class ImpactLab {
    private ImpactLab() {}
    private static final List<String> DEMOS=List.of("compositor","anime","neon","shockwave","heat","vortex","hero");
    private static final Map<UUID,List<Effects.Handle>> LIVE=new HashMap<>();
    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("vfxsample","impact_"+name); }
    private static final Point CENTER=Point.center(0,2,0);
    private static final int GOLD=0xffffbc58, CYAN=0xff5df3ff, VIOLET=0xff7750ff, INK=0xff101020;
    private static Effects.Definition definition(int duration,double radius,int color) {
        return new Effects.Definition(duration,radius,color,Effects.Shape.NONE,Effects.Material.NONE,null,null).withRange(256);
    }
    private static final ImpactFrame ANIME=ImpactFrame.builder().palette(INK,0xffc5ebff,0xffffffff)
        .threshold(.48f,.025f).posterize(4).contour(.9f).halftone(.8f).streaks(.8f).contrast(.7f).build();
    private static final ImpactFrame NEON=ImpactFrame.builder().palette(0xff160927,0xffa400e0,CYAN,0xfffff3c8)
        .threshold(.47f,.06f).contour(.65f).posterize(6).streaks(.55f).build();

    public static void register() {
        Effects.register(id("compositor"),definition(480,18,CYAN));
        Effects.beams(id("compositor"),Beam.builder(CENTER,Point.center(0,12,0)).width(.3f,2.7f)
            .color(0xffffffff,CYAN).emission(Emission.builder().core(0xffffffff,3).halo(CYAN,VIOLET,1.2f,.65f).build()).build());
        Effects.register(id("anime"),definition(160,18,CYAN));
        Effects.timeline(id("anime"),Timeline.builder(160).track("grade",
            keyframe(0,0),keyframe(28,0),keyframe(29,1),keyframe(31,1),keyframe(32,0),
            keyframe(72,0),keyframe(73,1),keyframe(77,.0f),keyframe(160,0)).build());
        Effects.register(id("neon"),definition(180,18,VIOLET));
        Effects.timeline(id("neon"),Timeline.builder(180)
            .phase("pulse",20,150,15,20)
            .track("grade",keyframe(0,0),keyframe(24,0),keyframe(26,.85f),keyframe(31,.35f),
                keyframe(80,.75f),keyframe(150,0)).build());
        Effects.impactFrames(id("neon"),ImpactFrame.builder().palette(0xff10001c,0xff8c00d8,CYAN,0xffffdca0)
            .threshold(.4f,.09f).posterize(6).paletteMix(.92f).halftone(.35f).contour(.75f).track("grade").build());
        Effects.beams(id("neon"),Beam.builder(CENTER,Point.center(0,18,0)).width(.55f,4)
            .color(0xfff8dbff,VIOLET).weightPhase("pulse").emission(Emission.builder()
                .core(0xffe8b0ff,4).halo(VIOLET,0xff4500d9,1.7f,1.1f).whiteHot(.2f).build()).build());
        Effects.lights(id("neon"),Light.point(CENTER).color(VIOLET).intensity(3).radius(10).weightPhase("pulse").build());

        Effects.register(id("shockwave"),definition(120,30,GOLD));
        Effects.timeline(id("shockwave"),Timeline.builder(120)
            .phase("wave",20,95,2,18)
            .track("radius",keyframe(20,.5f),keyframe(95,27f,Timeline.Easing.EASE_OUT)).build());
        Effects.distortions(id("shockwave"),Distortion.builder(Distortion.Mode.SHOCKWAVE,ScreenRegion.shell(CENTER,1,.23f))
            .strength(.95f).frequency(1).speed(.3f).falloff(.8f).track(Distortion.Param.RADIUS,"radius")
            .weightPhase("wave").chromatic(.65f).build());

        Effects.register(id("heat"),definition(240,20,GOLD));
        Effects.timeline(id("heat"),Timeline.builder(240).phase("hot",0,240,20,30).build());
        Effects.distortions(id("heat"),Distortion.builder(Distortion.Mode.HEAT,
            ScreenRegion.segment(Point.anchor(0,1.2,0),Point.anchorEye(0,2.5,0),2.25f,.45f))
            .strength(.65f).frequency(6).speed(1.8f).noise(.8f).weightPhase("hot").build());

        Effects.register(id("vortex"),definition(240,22,VIOLET));
        Effects.timeline(id("vortex"),Timeline.builder(240).phase("field",0,240,30,40).build());
        Effects.distortions(id("vortex"),
            Distortion.builder(Distortion.Mode.VORTEX,ScreenRegion.sphere(CENTER,9,.5f))
                .strength(.8f).frequency(3).speed(.75f).weightPhase("field").chromatic(.45f).build(),
            Distortion.builder(Distortion.Mode.GRAVITY,ScreenRegion.sphere(CENTER,5,.6f))
                .strength(.55f).weightPhase("field").build());

        Effects.register(id("hero"),definition(180,48,CYAN).withPriority(Effects.Priority.HERO));
        var timeline=Timeline.builder(180)
            .phase("charge",0,62,18,10).phase("column",60,140,2,40).phase("shock",64,148,1,40)
            .phase("after",70,180,8,48)
            .track("beam",keyframe(0,0),keyframe(60,0),keyframe(66,1,Timeline.Easing.EASE_OUT))
            .track("radius",keyframe(64,.6f),keyframe(148,36f,Timeline.Easing.EASE_OUT))
            .track("charge_radius",keyframe(0,1f),keyframe(58,8f,Timeline.Easing.EASE_IN_OUT))
            .marker("impact",64).build();
        Effects.timeline(id("hero"),timeline);
        var star=Emission.builder().core(0xffeaffff,5).halo(CYAN,VIOLET,1.5f,1)
            .body(.55f).whiteHot(.45f).gradient(0xffffffff,CYAN,VIOLET).build();
        var chroma=Emission.builder().core(CYAN,2.2f).halo(CYAN,VIOLET,1.2f,.75f)
            .body(.6f).whiteHot(.1f).build();
        Beam beam=Beam.builder(Point.center(0,80,0),CENTER).width(.85f,6f).color(0xffffffff,CYAN)
            .pulses(3,2,14).track(Beam.Param.REVEAL,"beam").weightPhase("column").emission(star).build();
        Effects.beams(id("hero"),beam);
        Effects.lights(id("hero"),Light.along(beam).radius(18).intensity(3.8f).color(CYAN).build(),
            Light.point(CENTER).radius(24).intensity(4).color(VIOLET).weightPhase("shock").build());
        Effects.trails(id("hero"),
            Trail.path(CENTER,Trail.Paths.helix(3.2,12,2.2,.7)).width(.6f).segments(48)
                .gradient(0xffffffff,CYAN,VIOLET).emission(chroma).weightPhase("charge").build(),
            Trail.path(CENTER,(s,t,out)->{
                double a=s*Math.TAU;
                double radius=t.value("radius");
                out[0]=Math.cos(a)*radius;out[1]=.1+Math.sin(a*3)*.12;out[2]=Math.sin(a)*radius;
            }).width(.35f).segments(64).emission(chroma).weightPhase("shock").build());
        Effects.atmosphere(id("hero"),Atmosphere.builder().sky(0xff0e0c31,0xff41356a,.65f)
            .fog(0xff31265c,.13f,22,160).ambient(0xff8070ff,.21f).weightPhase("charge").build());
        Effects.distortions(id("hero"),
            Distortion.builder(Distortion.Mode.VORTEX,ScreenRegion.sphere(CENTER,2,.45f)).strength(.55f)
                .track(Distortion.Param.RADIUS,"charge_radius").weightPhase("charge").chromatic(.3f).build(),
            Distortion.builder(Distortion.Mode.SHOCKWAVE,ScreenRegion.shell(CENTER,1,.2f)).strength(1)
                .track(Distortion.Param.RADIUS,"radius").weightPhase("shock").frequency(1).speed(.4f).chromatic(.8f).build(),
            Distortion.builder(Distortion.Mode.HEAT,ScreenRegion.segment(CENTER,Point.center(0,80,0),3,.7f))
                .strength(.4f).weightPhase("column").frequency(4).noise(.4f).build());
        Effects.impactFrames(id("hero"),
            ImpactFrame.builder().palette(INK,0xffa6d3ff,0xffffffff).threshold(.48f,.02f).contour(.9f)
                .posterize(3).streaks(.9f).timing(64,3).build(),
            ImpactFrame.builder().palette(0xff090f25,VIOLET,CYAN,0xffffffff).threshold(.48f,.05f).contour(.35f)
                .paletteMix(.75f).intensity(.9f).timing(67,5).build());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var command=Commands.literal("impact");
        for(String name:DEMOS) command.then(Commands.literal(name).executes(ctx->start(ctx.getSource(),name,1)));
        command.then(Commands.literal("stress").then(Commands.argument("count",IntegerArgumentType.integer(1,8))
            .executes(ctx->start(ctx.getSource(),"shockwave",IntegerArgumentType.getInteger(ctx,"count")))));
        command.then(Commands.literal("stop").executes(ctx->stop(ctx.getSource().getPlayerOrException())?1:0));
        return command;
    }

    public static void clear() { LIVE.clear(); }

    public static boolean stop(ServerPlayer player) {
        var existing=LIVE.remove(player.getUUID());
        if(existing==null) return false;
        for(var handle:existing) handle.stop();
        return true;
    }
    private static int start(CommandSourceStack source,String name,int count) throws CommandSyntaxException {
        ServerPlayer player=source.getPlayerOrException();
        stop(player);
        Vec3 look=player.getLookAngle();
        Vec3 forward=new Vec3(look.x,0,look.z).normalize();
        Vec3 side=new Vec3(-forward.z,0,forward.x);
        Vec3 center=player.position().add(forward.scale(name.equals("hero")?20:12));
        List<Effects.Handle> handles=new ArrayList<>();
        for(int i=0;i<count;i++){
            Placement placement=name.equals("heat") ? Placement.on(player).withCaster(player)
                : Placement.at(center.add(side.scale(i*4-(count-1)*2)),player.getYRot(),0).withCaster(player);
            Effects.start(id(name),player.serverLevel(),placement).ifPresent(handles::add);
        }
        if(handles.isEmpty()) return 0;
        LIVE.put(player.getUUID(),handles);
        source.sendSuccess(()->Component.translatable("vfxsample.impact.started",name,handles.size()),false);
        return handles.size();
    }

    /** Client callbacks are isolated so the common registration never loads FilmApi or client classes on a server. */
    public static final class Client {
        private Client() {}
        private static final String[] COMPARISON={"Baseline","Bloom","Flash","Desaturation","Contrast",
            "Chromatic aberration","Zoom blur","Vignette","Afterimage","Grain","Shake","Combined"};

        public static void setup() {
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("compositor"),post->{
                int stage=Math.min(11,(int)post.age()/40);
                float strength=(float)Math.sin(Math.PI*Math.min(1,(post.age()%40)/40.0));
                if(stage==1||stage==11) post.bloom(strength*.85f);
                if(stage==2||stage==11) post.flash(0xffffdeb0,strength*.45f);
                if(stage==3||stage==11) post.desaturate(strength);
                if(stage==4||stage==11) post.contrast(strength);
                if(stage==5||stage==11) post.aberration(strength);
                if(stage==6||stage==11) post.zoomBlur(strength*.6f);
                if(stage==7||stage==11) post.vignette(0xff201040,strength*.7f);
                if(stage==8||stage==11) post.afterimage(strength*.65f);
                if(stage==9||stage==11) post.grain(strength);
                if(stage==10||stage==11) post.shake(strength*.65f);
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.hud(id("compositor"),hud->{
                int stage=Math.min(11,(int)(hud.time().progress()*480)/40);
                var mc=net.minecraft.client.Minecraft.getInstance();
                hud.graphics().drawCenteredString(mc.font,Component.translatableWithFallback("vfxsample.impact.stage."+stage,COMPARISON[stage]),hud.graphics().guiWidth()/2,24,0xffffffff);
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("anime"),post->{
                float grade=post.timeline().value("grade");
                post.impact(post.age()<60?ANIME:NEON,grade);
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.post(id("hero"),post->{
                var t=post.timeline();
                float charge=t.weight("charge"), shock=t.weight("shock");
                post.vignette(0xff171232,.26f*charge);
                post.bloom(.65f*t.weight("column"));
                post.zoomBlur(.35f*shock); post.aberration(.5f*shock); post.shake(.42f*shock);
            });
            dev.calamidade_awakening.api.v1.client.AddonLayers.film(id("hero"),film->List.of(
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(0,60,10,(s,p,k)->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p,-8+10*k,6+5*k,15),s.target(),67f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.cut(60,75,(s,p,k)->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p,9,5,15+4*k),s.target(),76f)),
                cyou.rimuru.rimulib.mc1211.client.api.FilmApi.sweep(75,160,15,(s,p,k)->
                    cyou.rimuru.rimulib.mc1211.client.api.FilmApi.pose(s.aroundTarget(p,9-15*k,8+9*k,19+3*k),s.target(),72f))));
        }
    }
}
