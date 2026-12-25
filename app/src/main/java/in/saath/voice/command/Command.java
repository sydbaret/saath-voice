package in.saath.voice.command;
public interface Command {
    boolean canHandle(String rawInput);
    void execute();
}
