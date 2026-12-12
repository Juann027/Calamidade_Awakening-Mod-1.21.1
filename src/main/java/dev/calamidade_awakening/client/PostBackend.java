package dev.calamidade_awakening.client;

import java.util.function.Consumer;

/** Engine post passes. Uniform writers are scoped to one callback, which may run after submission. */
interface PostBackend {
    void install();
    void releaseScreen();
    float shake();
    String shakeSource();

    interface Frame {
        void pass(String program, Consumer<Uniforms> bind);
    }

    interface Uniforms {
        void f1(String name, float x);
        void f3(String name, float x, float y, float z);
        void f4(String name, float x, float y, float z, float w);
        void glTexture(String name, int texture);
    }
}
