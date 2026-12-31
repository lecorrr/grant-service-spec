package lab.testkit;

public final class Passwords {
    private Passwords() {}

    /** Everyone has one of their own, with an apostrophe in it for the script that forgets to quote. */
    public static String of(String user) {
        return user + "'s";
    }
}
