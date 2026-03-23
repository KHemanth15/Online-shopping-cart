import java.sql.*;
import java.util.*;

public class ShoppingCartApp {
    private static Scanner sc = new Scanner(System.in);
    private static int userId;

    public static void main(String[] args) {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            loginOrRegister();
            showMenu();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void loginOrRegister() throws SQLException {
        System.out.print("Username: ");
        String username = sc.nextLine();
        System.out.print("Password: ");
        String password = sc.nextLine();

        Connection conn = DBConnection.getConnection();
        PreparedStatement ps = conn.prepareStatement("SELECT id FROM users WHERE username=? AND password=?");
        ps.setString(1, username);
        ps.setString(2, password);
        ResultSet rs = ps.executeQuery();
        if (rs.next()) {
            userId = rs.getInt("id");
            System.out.println("Logged in successfully!");
        } else {
            System.out.print("Register new? (y/n): ");
            if (sc.nextLine().equalsIgnoreCase("y")) {
                ps = conn.prepareStatement("INSERT INTO users (username, password) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS);
                ps.setString(1, username);
                ps.setString(2, password);
                ps.executeUpdate();
                ResultSet keys = ps.getGeneratedKeys();
                keys.next();
                userId = keys.getInt(1);
                System.out.println("Registered and logged in!");
            } else {
                System.exit(0);
            }
        }
        conn.close();
    }

    private static void showMenu() throws SQLException {
        while (true) {
            System.out.println("\n1. View Products\n2. View Cart\n3. Add to Cart\n4. Remove from Cart\n5. Place Order\n6. Admin: Add Product\n0. Exit");
            int choice = sc.nextInt();
            sc.nextLine();

            switch (choice) {
                case 1: viewProducts(); break;
                case 2: viewCart(); break;
                case 3: addToCart(); break;
                case 4: removeFromCart(); break;
                case 5: placeOrder(); break;
                case 6: if (isAdmin()) addProduct(); break;
                case 0: return;
            }
        }
    }

    private static void viewProducts() throws SQLException {
        Connection conn = DBConnection.getConnection();
        Statement stmt = conn.createStatement();
        ResultSet rs = stmt.executeQuery("SELECT * FROM products WHERE stock > 0");
        while (rs.next()) {
            double basePrice = rs.getDouble("price");
            int gst = rs.getInt("gst_rate");
            double inclPrice = basePrice * (1 + gst / 100.0);
            System.out.printf("%d. %s - Rs %.2f incl. %d%% GST (Stock: %d)%n", 
                rs.getInt("id"), rs.getString("name"), inclPrice, gst, rs.getInt("stock"));
        }
        conn.close();
    }

    private static void viewCart() throws SQLException {
        Connection conn = DBConnection.getConnection();
        PreparedStatement ps = conn.prepareStatement(
            "SELECT p.id, p.name, c.quantity, p.price, p.gst_rate, p.price * (1 + p.gst_rate/100.0) * c.quantity as total_incl " +
            "FROM carts c JOIN products p ON c.product_id = p.id WHERE c.user_id = ?");
        ps.setInt(1, userId);
        ResultSet rs = ps.executeQuery();
        double total = 0;
        while (rs.next()) {
            double totalIncl = rs.getDouble("total_incl");
            int gst = rs.getInt("gst_rate");
            System.out.printf("%d. %s x%d @ %d%% GST - Rs %.2f%n", 
                rs.getInt("id"), rs.getString("name"), rs.getInt("quantity"), gst, totalIncl);
            total += totalIncl;
        }
        System.out.printf("Grand Total: Rs %.2f (incl. all GST)%n", total);
        conn.close();
    }

    private static void addToCart() throws SQLException {
        System.out.print("Product ID: ");
        int pid = sc.nextInt();
        System.out.print("Quantity: ");
        int qty = sc.nextInt();
        sc.nextLine();

        Connection conn = DBConnection.getConnection();
        try {
            // Check stock
            PreparedStatement check = conn.prepareStatement("SELECT stock FROM products WHERE id=?");
            check.setInt(1, pid);
            ResultSet rs = check.executeQuery();
            if (rs.next() && rs.getInt("stock") >= qty) {
                // Upsert cart
                PreparedStatement upsert = conn.prepareStatement(
                    "INSERT INTO carts (user_id, product_id, quantity) VALUES (?, ?, ?) " +
                    "ON DUPLICATE KEY UPDATE quantity = quantity + ?");
                upsert.setInt(1, userId);
                upsert.setInt(2, pid);
                upsert.setInt(3, qty);
                upsert.setInt(4, qty);
                upsert.executeUpdate();
                // Update stock
                PreparedStatement updateStock = conn.prepareStatement("UPDATE products SET stock = stock - ? WHERE id=?");
                updateStock.setInt(1, qty);
                updateStock.setInt(2, pid);
                updateStock.executeUpdate();
                System.out.println("Added to cart!");
            } else {
                System.out.println("Insufficient stock!");
            }
        } finally {
            conn.close();
        }
    }

    private static void removeFromCart() throws SQLException {
        System.out.print("Product ID: ");
        int pid = sc.nextInt();
        sc.nextLine();
        
        Connection conn = DBConnection.getConnection();
        try {
            // Get quantity to restore stock
            PreparedStatement getQty = conn.prepareStatement(
                "SELECT quantity FROM carts WHERE user_id=? AND product_id=?");
            getQty.setInt(1, userId);
            getQty.setInt(2, pid);
            ResultSet rs = getQty.executeQuery();
            if (rs.next()) {
                int qty = rs.getInt("quantity");
                // Restore stock first
                PreparedStatement restoreStock = conn.prepareStatement(
                    "UPDATE products SET stock = stock + ? WHERE id=?");
                restoreStock.setInt(1, qty);
                restoreStock.setInt(2, pid);
                restoreStock.executeUpdate();
            }
            // Delete from cart
            PreparedStatement ps = conn.prepareStatement("DELETE FROM carts WHERE user_id=? AND product_id=?");
            ps.setInt(1, userId);
            ps.setInt(2, pid);
            ps.executeUpdate();
            System.out.println("Removed from cart!");
        } finally {
            conn.close();
        }
    }

    private static void placeOrder() throws SQLException {
        Connection conn = DBConnection.getConnection();
        try {
            PreparedStatement ps = conn.prepareStatement("DELETE FROM carts WHERE user_id=?");
            ps.setInt(1, userId);
            ps.executeUpdate();
            System.out.println("Order placed successfully! Cart cleared.");
        } finally {
            conn.close();
        }
    }

    private static boolean isAdmin() throws SQLException {
        Connection conn = DBConnection.getConnection();
        try {
            PreparedStatement ps = conn.prepareStatement("SELECT username FROM users WHERE id=?");
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            if (rs.next() && rs.getString("username").equals("admin")) {
                return true;
            }
            return false;
        } finally {
            conn.close();
        }
    }

    private static void addProduct() throws SQLException {
        System.out.print("Name: ");
        String name = sc.nextLine();
        System.out.print("Price (base): ");
        double price = sc.nextDouble();
        System.out.print("Stock: ");
        int stock = sc.nextInt();
        System.out.print("GST Rate (%): ");
        int gst = sc.nextInt();
        sc.nextLine();

        Connection conn = DBConnection.getConnection();
        try {
            PreparedStatement ps = conn.prepareStatement("INSERT INTO products (name, price, stock, gst_rate) VALUES (?, ?, ?, ?)");
            ps.setString(1, name);
            ps.setDouble(2, price);
            ps.setInt(3, stock);
            ps.setInt(4, gst);
            ps.executeUpdate();
            System.out.println("Product added!");
        } finally {
            conn.close();
        }
    }
}
