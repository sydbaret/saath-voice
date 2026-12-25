package in.saath.voice.error;
public class ErrorHandler {
    public static String format(String message) {
        return message != null ? message : "An error occurred";
    }
}
