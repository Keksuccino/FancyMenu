package de.keksuccino.fancymenu.util.video.player;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;

/**
 * The shader program that converts the YUV planes of a video picture to RGB. All videos share one, which stays until the game closes.<br><br>
 *
 * It isn't one of Minecraft's core shaders, because Iris turns off the color output of all core shaders it doesn't know while a shader pack renders the world.
 * It also works without any resources, so resource reloads can't break it.
 */
final class VideoConversionProgram {

    private static final Logger LOGGER = LogManager.getLogger();

    // Draws one triangle that covers the whole picture. It needs no vertex buffers.
    private static final String VERTEX_SHADER = """
            #version 150

            void main() {
                gl_Position = vec4(float((gl_VertexID & 1) << 2) - 1.0, float((gl_VertexID & 2) << 1) - 1.0, 0.0, 1.0);
            }
            """;
    // The output has the size of the Y plane, and row 0 is the top of the picture in all textures
    private static final String FRAGMENT_SHADER = """
            #version 150

            uniform sampler2D YSampler;
            uniform sampler2D USampler;
            uniform sampler2D VSampler;
            // Three rows that turn (Y, U, V, 1) into red, green and blue, and the scale (xy) and offset (zw) from pixels of the picture to texture coordinates of the chroma planes
            uniform vec4 VideoInfo[4];

            out vec4 fragColor;

            void main() {
                vec2 chromaCoord = gl_FragCoord.xy * VideoInfo[3].xy + VideoInfo[3].zw;
                vec4 yuv = vec4(texelFetch(YSampler, ivec2(gl_FragCoord.xy), 0).r, textureLod(USampler, chromaCoord, 0.0).r, textureLod(VSampler, chromaCoord, 0.0).r, 1.0);
                fragColor = vec4(dot(VideoInfo[0], yuv), dot(VideoInfo[1], yuv), dot(VideoInfo[2], yuv), 1.0);
            }
            """;
    private static final String[] PLANE_SAMPLERS = {"YSampler", "USampler", "VSampler"};

    @Nullable
    private static VideoConversionProgram instance;
    private static boolean failed;

    private final int program;
    private final int vertexArray;
    private final int videoInfoLocation;

    private VideoConversionProgram() {
        this.program = createProgram();
        this.vertexArray = GL32.glGenVertexArrays();
        this.videoInfoLocation = GL32.glGetUniformLocation(this.program, "VideoInfo");
        int previousProgram = GL32.glGetInteger(GL32.GL_CURRENT_PROGRAM);
        GL32.glUseProgram(this.program);
        for (int plane = 0; plane < PLANE_SAMPLERS.length; plane++) {
            GL32.glUniform1i(GL32.glGetUniformLocation(this.program, PLANE_SAMPLERS[plane]), plane);
        }
        GL32.glUseProgram(previousProgram);
    }

    /**
     * Returns NULL if the graphics driver can't compile the program. Has to get called on the render thread.
     */
    @Nullable
    static VideoConversionProgram get() {
        if ((instance == null) && !failed) {
            try {
                instance = new VideoConversionProgram();
            } catch (IllegalStateException ex) {
                failed = true;
                LOGGER.error("[FANCYMENU] Failed to create the shader program for videos! Videos stay invisible.", ex);
            }
        }
        return instance;
    }

    private static int createProgram() {
        int vertexShader = compile(GL32.GL_VERTEX_SHADER, VERTEX_SHADER);
        int fragmentShader = compile(GL32.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
        int program = GL32.glCreateProgram();
        GL32.glAttachShader(program, vertexShader);
        GL32.glAttachShader(program, fragmentShader);
        GL32.glLinkProgram(program);
        // They stay alive as long as the program needs them
        GL32.glDeleteShader(vertexShader);
        GL32.glDeleteShader(fragmentShader);
        if (GL32.glGetProgrami(program, GL32.GL_LINK_STATUS) == GL32.GL_FALSE) throw new IllegalStateException("Failed to link: " + GL32.glGetProgramInfoLog(program));
        return program;
    }

    private static int compile(int type, @NotNull String source) {
        int shader = GL32.glCreateShader(type);
        GL32.glShaderSource(shader, source);
        GL32.glCompileShader(shader);
        if (GL32.glGetShaderi(shader, GL32.GL_COMPILE_STATUS) == GL32.GL_FALSE) throw new IllegalStateException("Failed to compile: " + GL32.glGetShaderInfoLog(shader));
        return shader;
    }

    /**
     * Converts the planes that are bound to the texture units 0 to 2 and writes the result into the bound framebuffer.
     *
     * @param videoInfo See {@link VideoColorConversion}.
     */
    void draw(float @NotNull [] videoInfo) {
        GL32.glUseProgram(this.program);
        GL32.glUniform4fv(this.videoInfoLocation, videoInfo);
        GL32.glBindVertexArray(this.vertexArray);
        GL32.glDrawArrays(GL32.GL_TRIANGLES, 0, 3);
    }

}
