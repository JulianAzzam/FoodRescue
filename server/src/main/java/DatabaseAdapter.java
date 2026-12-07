public class DatabaseAdapter {

    private int port;
    private String url;
    private String password;
    private String username;

    public DatabaseAdapter(int port, String url,
                           String password, String username) {

        this.port = port;
        this.url = url;
        this.password = password;
        this.username = username;
    }

    public void initialize() {
        throw new UnsupportedOperationException();
    }

    public boolean execute(String sql) {
        throw new UnsupportedOperationException();
    }
}