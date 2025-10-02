package ua.university.lab1;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.swing.JList;

public class Main {
	private static final String DB_URL = "jdbc:sqlite:agify.db";
	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final HttpClient HTTP = HttpClient.newHttpClient();

	public static void main(String[] args) {
		SwingUtilities.invokeLater(() -> {
			try { UIManager.setLookAndFeel(new FlatLightLaf()); } catch (Exception ignored) {}
			createAndShowGUI();
		});
	}

	private static void createAndShowGUI() {
		ensureDatabase();

		JFrame frame = new JFrame("Lab1");
		frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

		JPanel content = new JPanel(new BorderLayout());
		content.setBorder(new EmptyBorder(12, 12, 12, 12));

		JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
		JLabel countryLabel = new JLabel("Country:");
		JComboBox<CountryItem> countryCombo = new JComboBox<>(buildCountryModel());
		countryCombo.setPreferredSize(new Dimension(180, 28));
		countryCombo.setRenderer(new CountryRenderer());
		selectDefaultCountry(countryCombo, "UA");

		JLabel nameLabel = new JLabel("Name:");
		JTextField nameField = new JTextField(16);
		nameField.setPreferredSize(new Dimension(200, 28));

		JButton queryBtn = new JButton("Query & Save");
		JButton showDbBtn = new JButton("Show DB");

		top.add(countryLabel);
		top.add(countryCombo);
		top.add(nameLabel);
		top.add(nameField);
		top.add(queryBtn);
		top.add(showDbBtn);

		DefaultTableModel tableModel = new DefaultTableModel(new Object[]{"Name", "Age", "Count", "CountryId", "QueriedAt"}, 0) {
			@Override public boolean isCellEditable(int row, int column) { return false; }
		};
		JTable table = new JTable(tableModel);
		table.setRowHeight(24);
		table.getTableHeader().setReorderingAllowed(false);
		table.setAutoCreateRowSorter(true);
		table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
		JScrollPane scrollPane = new JScrollPane(table);
		scrollPane.setPreferredSize(new Dimension(800, 300));

		JLabel status = new JLabel("Ready");
		status.setBorder(new EmptyBorder(6, 6, 6, 6));

		content.add(top, BorderLayout.NORTH);
		content.add(scrollPane, BorderLayout.CENTER);
		content.add(status, BorderLayout.SOUTH);
		frame.setContentPane(content);

		queryBtn.addActionListener((ActionEvent e) -> {
			String name = nameField.getText().trim();
			CountryItem sel = (CountryItem) countryCombo.getSelectedItem();
			String countryCode = sel != null ? sel.code : null;
			if (name.isEmpty()) {
				JOptionPane.showMessageDialog(frame, "Please enter a name.");
				return;
			}
			try {
				status.setText("Requesting...");
				ApiResult result = queryAgify(name, countryCode);
				// Unknown name handling: Agify returns age=null and count=0 for unseen names
				boolean unknown = (result == null) || (result.age == null && (result.count == null || result.count == 0));
				if (unknown) {
					status.setText("Uh oh. " + name + " is unknown to us");
					JOptionPane.showMessageDialog(frame,
							"Uh oh. '" + name + "' is unknown to us\nTry another name or remove the country filter.",
							"No data",
							JOptionPane.INFORMATION_MESSAGE);
					return; // don't save unknowns
				}
				saveResult(result);
				status.setText("Saved: " + result.name + (result.countryId != null ? ("/" + result.countryId) : "") + ", age=" + result.age);
				loadAll(tableModel);
			} catch (Exception ex) {
				status.setText("Error: " + ex.getMessage());
				JOptionPane.showMessageDialog(frame, "Error: " + ex.getMessage());
			}
		});

		showDbBtn.addActionListener((ActionEvent e) -> {
			status.setText("Loading from DB...");
			loadAll(tableModel);
			status.setText("Loaded " + tableModel.getRowCount() + " rows");
		});

		loadAll(tableModel);
		frame.setSize(900, 500);
		frame.setLocationRelativeTo(null);
		frame.setVisible(true);
	}

	private static CountryItem[] buildCountryModel() {
		List<CountryItem> items = new ArrayList<>();
		items.add(new CountryItem(null, "Global"));
		String[] iso = Locale.getISOCountries();
		Arrays.stream(iso)
				.map(code -> new Locale("", code))
				.map(loc -> new CountryItem(loc.getCountry(), loc.getDisplayCountry(Locale.ENGLISH)))
				.sorted(Comparator.comparing(ci -> ci.name))
				.forEach(items::add);
		return items.toArray(new CountryItem[0]);
	}

	private static void selectDefaultCountry(JComboBox<CountryItem> combo, String code) {
		for (int i = 0; i < combo.getItemCount(); i++) {
			CountryItem ci = combo.getItemAt(i);
			if (ci.code != null && ci.code.equalsIgnoreCase(code)) {
				combo.setSelectedIndex(i);
				return;
			}
		}
		combo.setSelectedIndex(0); // Global
	}

	private static class CountryRenderer extends BasicComboBoxRenderer {
		@Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
			Component c = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
			if (value instanceof CountryItem) {
				CountryItem ci = (CountryItem) value;
				setText(ci.code == null ? "🌐  Global" : (ci.code + "  " + ci.name));
			}
			return c;
		}
	}

	private static void ensureDatabase() {
		try (Connection conn = DriverManager.getConnection(DB_URL)) {
			try (Statement st = conn.createStatement()) {
				st.executeUpdate("CREATE TABLE IF NOT EXISTS agify_results (" +
					"id INTEGER PRIMARY KEY AUTOINCREMENT, " +
					"name TEXT NOT NULL, " +
					"age INTEGER, " +
					"count INTEGER, " +
					"country_id TEXT, " +
					"queried_at TEXT NOT NULL"
					+ ")");
			}
		} catch (SQLException e) {
			throw new RuntimeException("DB init failed", e);
		}
	}

	private static ApiResult queryAgify(String name, String countryIdParam) throws IOException, InterruptedException {
		StringBuilder url = new StringBuilder("https://api.agify.io?name=")
				.append(Utils.urlEncode(name));
		if (countryIdParam != null && !countryIdParam.isEmpty()) {
			url.append("&country_id=").append(Utils.urlEncode(countryIdParam));
		}
		HttpRequest request = HttpRequest.newBuilder(URI.create(url.toString()))
				.header("Accept", "application/json")
				.GET()
				.build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new IOException("HTTP " + response.statusCode());
		}
		JsonNode node = MAPPER.readTree(response.body());
		String respName = node.path("name").asText(null);
		Integer age = node.path("age").isNumber() ? node.get("age").asInt() : null;
		Integer count = node.path("count").isNumber() ? node.get("count").asInt() : null;
		String countryId = node.path("country_id").isTextual() ? node.get("country_id").asText() : null;
		String queriedAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
		return new ApiResult(respName, age, count, countryId, queriedAt);
	}

	private static void saveResult(ApiResult r) {
		String sql = "INSERT INTO agify_results(name, age, count, country_id, queried_at) VALUES (?, ?, ?, ?, ?)";
		try (Connection conn = DriverManager.getConnection(DB_URL);
			 PreparedStatement ps = conn.prepareStatement(sql)) {
			ps.setString(1, r.name);
			if (r.age == null) ps.setNull(2, java.sql.Types.INTEGER); else ps.setInt(2, r.age);
			if (r.count == null) ps.setNull(3, java.sql.Types.INTEGER); else ps.setInt(3, r.count);
			ps.setString(4, r.countryId);
			ps.setString(5, r.queriedAt);
			ps.executeUpdate();
		} catch (SQLException e) {
			throw new RuntimeException("Save failed", e);
		}
	}

	private static void loadAll(DefaultTableModel model) {
		model.setRowCount(0);
		String sql = "SELECT name, age, count, country_id, queried_at FROM agify_results ORDER BY id DESC";
		try (Connection conn = DriverManager.getConnection(DB_URL);
			 Statement st = conn.createStatement();
			 ResultSet rs = st.executeQuery(sql)) {
			while (rs.next()) {
				Object name = rs.getString(1);
				Object age = rs.getObject(2);
				Object count = rs.getObject(3);
				Object country = rs.getString(4);
				Object ts = rs.getString(5);
				model.addRow(new Object[]{name, age, count, country, ts});
			}
		} catch (SQLException e) {
			throw new RuntimeException("Load failed", e);
		}
	}

	private static class ApiResult {
		final String name;
		final Integer age;
		final Integer count;
		final String countryId;
		final String queriedAt;

		ApiResult(String name, Integer age, Integer count, String countryId, String queriedAt) {
			this.name = name;
			this.age = age;
			this.count = count;
			this.countryId = countryId;
			this.queriedAt = queriedAt;
		}

		@Override public String toString() {
			return "ApiResult{" +
					"name='" + name + '\'' +
					", age=" + age +
					", count=" + count +
					", countryId='" + countryId + '\'' +
					", queriedAt='" + queriedAt + '\'' +
					'}';
		}
	}

	private static class CountryItem {
		final String code; // null = Global
		final String name;
		CountryItem(String code, String name) { this.code = code; this.name = name; }
		@Override public String toString() { return code == null ? "Global" : (code + " " + name); }
	}
} 