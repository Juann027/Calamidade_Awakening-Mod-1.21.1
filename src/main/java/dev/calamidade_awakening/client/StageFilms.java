package dev.calamidade_awakening.client;

import cyou.rimuru.rimulib.mc1211.client.api.FilmApi;
import cyou.rimuru.rimulib.mc1211.client.cinematic.Subject;
import dev.calamidade_awakening.api.VisualKind;
import dev.calamidade_awakening.client.geometry.Timeline;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Arbitrate one scene shot or a compatibility film. */
public final class StageFilms implements CameraBackend {
    @Override public boolean active() { return NativeShot.active() || FilmApi.active(); }
    @Override public void enableKey() { FilmApi.enableKey(); }

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private final PlaybackState playback = new PlaybackState();
    private Subject subject;
    private VisualKind kind;

    private long order;

    /** 0.22.0: true when the scene camera frames the real actors. */
    private static boolean actorShots(dev.calamidade_awakening.api.v1.CinematicCamera camera) {
        for (var shot : camera.shots())
            if (shot.kind() == dev.calamidade_awakening.api.v1.CinematicCamera.Shot.Kind.ACTORS) return true;
        return false;
    }
    public void end(long instance) { if (kind != null && instance == order) cancel(); }
    public void start(Vec3 center, VisualKind selected, long instance) {
        Minecraft mc = Minecraft.getInstance();
        if (Boolean.getBoolean("calamidade.traceCamera"))
            LOGGER.info("Film request {} automatic {} active {}", instance, FilmApi.automatic(), FilmApi.active());
        if (mc.player == null || mc.level == null || active() || !FilmApi.automatic()
            || dev.calamidade_awakening.api.ActionDirectorState.SHARED.winner() != null) return;
        // A second request can arrive before the queued film reaches its first frame.
        if (subject != null) cancel();
        playback.reset();
        order = instance;

        kind = selected;
        if (selected.cinematic() != null && selected.cinematic().camera() != null
            && NativeShot.start(mc, order, Math.max(1, selected.duration), actorShots(selected.cinematic().camera()))) return;
        subject = FilmApi.follow(mc.player, center);
        var addon = selected.addon();
        // 0.17.1: a cinematic scene's camera, evaluated every frame by the scene (RimuLib plays, blends and restores it).
        var scene = selected.cinematic();
        if (scene != null && scene.camera() != null) {
            String tier = addon != null ? addon.card().tier() : "AWAKENING";
            long id = instance;
            var shot = FilmApi.cut(0, Math.max(1, selected.duration), (s, partial, k) -> {
                var eye = s.eye(partial);
                var pose = ClientHooks.cinematicPose(id, eye, partial);
                return pose != null ? new cyou.rimuru.rimulib.mc1211.client.cinematic.CameraPose(
                    pose.position(), pose.look(), pose.fov(), pose.roll())
                    : FilmApi.pose(eye, s.target(), Minecraft.getInstance().options.fov().get());
            });
            FilmApi.play(FilmApi.film(subject, tier, kind.localizedTitle(), kind.color, List.of(shot)));
            return;
        }
        // 0.6.0: an addon film builder replaces the card's linear shots.
        var builder = dev.calamidade_awakening.api.v1.client.AddonLayers.film(selected.networkKey());
        if (builder != null) {
            List<cyou.rimuru.rimulib.mc1211.client.cinematic.Shot> custom;
            try {
                custom = builder.apply(new dev.calamidade_awakening.api.v1.client.AddonLayers.Film(
                    subject, center, selected.duration, instance, selected.clock()));
            } catch (RuntimeException failure) {
                LOGGER.error("Film builder for {} failed", selected.networkKey(), failure);
                custom = null;
            }
            if (custom == null || custom.isEmpty()) {
                cancel();
                return;
            }
            String tier = addon != null ? addon.card().tier() : "AWAKENING";
            FilmApi.play(FilmApi.film(subject, tier, kind.localizedTitle(), kind.color, List.copyOf(custom)));
            return;
        }
        if (addon != null && !addon.card().camera().isEmpty()) {
            var shots = new java.util.ArrayList<cyou.rimuru.rimulib.mc1211.client.cinematic.Shot>();
            var last = addon.card().camera().getFirst();
            int from = 0;
            for (var next : addon.card().camera()) {
                var previous = last;
                shots.add(FilmApi.cut(from,next.endTick(),(s,partial,k) -> {
                    double t = Timeline.smooth(k);
                    Vec3 p = previous.camera().lerp(next.camera(),t);
                    return FilmApi.pose(s.aroundTarget(partial,p.x,p.y,p.z),s.target(),
                        (float)(previous.fov()+(next.fov()-previous.fov())*t));
                }));
                from = next.endTick();
                last = next;
            }
            FilmApi.play(FilmApi.film(subject,addon.card().tier(),kind.localizedTitle(),kind.color,shots));
            return;
        }
        if (kind == VisualKind.NEXUS) {
            var shots = List.of(
                FilmApi.cut(0, 80, (s, partial, k) -> FilmApi.pose(
                    s.aroundTarget(partial, 12 - 5*k, 5 + k, 17 - 3*k), s.target(), 64f)),
                FilmApi.sweep(80, 150, 14, (s, partial, k) -> FilmApi.pose(
                    s.aroundTarget(partial, 7, 6, 14), s.target(), 58f)),
                FilmApi.sweep(150, 198, 12, (s, partial, k) -> FilmApi.pose(
                    s.aroundTarget(partial, 7 + 4*k, 6 + 3*k, 14 + 5*k), s.target(), 67f)));
            FilmApi.play(FilmApi.film(subject, "AWAKENING", kind.localizedTitle(), kind.color, shots));
            return;
        }
        int first = (int) (kind.duration * .22);
        int second = (int) (kind.duration * .65);
        int end = Math.max(second + 1, kind.duration - 6);
        double radius = Math.max(8, kind.radius * 1.4);
        var shots = List.of(
            FilmApi.cut(0, first, (s, partial, k) ->
                FilmApi.pose(s.aroundTarget(partial, 2 + k * 4, 3 + k * 3, radius), s.target(), 65f)),
            FilmApi.sweep(first, second, 16, (s, partial, k) ->
                FilmApi.pose(s.aroundTarget(partial, radius * (.8 - 1.6 * k), 6 + k * 3, radius), s.target(), 59f)),
            FilmApi.sweep(second, end, 18, (s, partial, k) ->
                FilmApi.pose(s.aroundTarget(partial, -8 + k * 6, 8 - k * 4, radius - k * 3), s.target(), 70f))
        );
        FilmApi.play(FilmApi.film(subject, "AWAKENING", kind.localizedTitle(), kind.color, shots));
    }

    /** 0.17.1: true while the playing film is a cinematic scene camera. */
    public boolean cinematic() {
        return NativeShot.active() || subject != null && kind != null && kind.cinematic() != null && kind.cinematic().camera() != null && FilmApi.active();
    }

    public float orbitalMix(float partial) {
        if (subject == null || kind == null || !kind.orbital || FilmApi.weight(subject) <= .001f) return 0;
        double p = FilmApi.time(subject, partial) / kind.duration;
        return (float) (Timeline.envelope(p, .22, .32, .57, .69) * FilmApi.weight(subject));
    }

    public float seconds(float partial) {
        return subject == null ? 0 : FilmApi.time(subject, partial) / 20f;
    }

    @Override public void tick() {
        if (NativeShot.active()) {
            NativeShot.tick(Minecraft.getInstance());
            if (!NativeShot.active() || FilmApi.active() || !FilmApi.automatic()) cancel();
            return;
        }
        if (subject != null && playback.finished(FilmApi.active())) {
            if (Boolean.getBoolean("calamidade.traceCamera")) LOGGER.info("Film inactive {}", order);
            cancel();
        }
    }

    @Override public String owner() { return kind == null ? "-" : kind.networkKey() + "#" + order; }

    public void cancel() {
        NativeShot.stop();
        kind = null;
        if (subject != null) {
            FilmApi.stop(subject);
            playback.reset();
            subject = null;
        }
    }
}
