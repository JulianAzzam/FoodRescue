

import java.util.ArrayList;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.Duration;

public class DatabaseAdapter {
    private int port;
    private String url;
    private String password;
    private String username;

    public DatabaseAdapter(int port, String url, String password, String username) {
        this.port = port;
        this.url = url;
        this.password = password;
        this.username = username;
    }

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getPassword() { return password; } //probably get rid of this
    public void setPassword(String password) { this.password = password; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public void initialize() { throw new UnsupportedOperationException("Not implemented"); }
    public boolean execute(String sql) { throw new UnsupportedOperationException("Not implemented"); }
}
