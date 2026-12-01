package dev.rivoo.minecraft.core.platform;

/**
 * Uma implementação do plugin para um tipo de servidor (Paper moderno; Spigot e versões antigas). O
 * jar tem uma só entrada, que escolhe a implementação ao ligar; cada uma tem um construtor público que
 * recebe o plugin (JavaPlugin) e monta tudo em {@link #enable()}.
 */
public interface PluginImpl {
    void enable();

    void disable();
}
