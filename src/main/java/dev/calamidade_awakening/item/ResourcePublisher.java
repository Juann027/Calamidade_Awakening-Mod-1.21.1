package dev.calamidade_awakening.item;

/** Binds addon resources independently of the skill registry. */
@FunctionalInterface
public interface ResourcePublisher {
    ResourcePublisher INSTANCE = cyou.rimuru.rimulib.mc1211.api.RimulibApi::connect;

    void publish(String namespace, Class<?> owner);
}
