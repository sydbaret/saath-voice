public class CheckContext {
    public static void main(String[] args) {
        try {
            Class<?> ctx = Class.forName("android.content.Context");
            System.out.println("Context class: " + ctx.getName());
        } catch (ClassNotFoundException e) {
            System.out.println("Context not found: " + e.getMessage());
        }
    }
}
