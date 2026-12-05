/*
 * EduTrack - Student Course and Prerequisite Management System
 * ------------------------------------------------------------
 * Single-file Java Swing application (Java 8+). The core data structures are
 * implemented by hand; no ready-made Tree, HashMap or Graph libraries are used.
 *
 *   Academic Tree ... program -> year level -> subject   (AcademicTree)
 *   Search .......... student records by Student ID      (HashTable)
 *   Prerequisites ... directed graph of subject links    (CourseGraph)
 *
 * Compile and run:
 *   javac StudentCourseSystem.java
 *   java StudentCourseSystem
 *
 * Student records are saved to  <home>/EduTrack/student_records.txt
 */

import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.List;
import java.util.regex.Pattern;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.plaf.basic.BasicTreeUI;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeCellRenderer;

public class StudentCourseSystem {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
                // Keep the default look and feel.
            }
            new MainFrame().setVisible(true);
        });
    }
}

/* ===================================================================== */
/*                               DOMAIN MODELS                           */
/* ===================================================================== */

class Student {
    final String id;
    String firstName;
    String lastName;
    String program;
    int yearLevel;
    final Set<String> completed = new TreeSet<>();

    Student(String id, String firstName, String lastName, String program, int yearLevel) {
        this.id = id;
        this.firstName = firstName;
        this.lastName = lastName;
        this.program = program;
        this.yearLevel = yearLevel;
    }

    String fullName() {
        return firstName + " " + lastName;
    }

    String completedText() {
        return String.join(", ", completed);
    }
}

class Subject {
    final String code;
    final String title;
    final int units;

    Subject(String code, String title, int units) {
        this.code = code;
        this.title = title;
        this.units = units;
    }
}

/* ===================================================================== */
/*                  HASH TABLE  (own hash + separate chaining)           */
/* ===================================================================== */

class HashTable<K, V> {

    private static class Entry<K, V> {
        final K key;
        V value;
        Entry<K, V> next;

        Entry(K key, V value, Entry<K, V> next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }
    }

    private Entry<K, V>[] buckets;
    private int size;
    private int collisions;

    @SuppressWarnings("unchecked")
    HashTable(int capacity) {
        buckets = (Entry<K, V>[]) new Entry[capacity];
    }

    /** Own hash function: polynomial rolling hash over the key's characters. */
    int hash(K key) {
        String s = String.valueOf(key);
        int h = 7;
        for (int i = 0; i < s.length(); i++) {
            h = 31 * h + s.charAt(i);
        }
        return h & 0x7fffffff;
    }

    int indexOf(K key) {
        return hash(key) % buckets.length;
    }

    /** Inserts a new entry, or replaces the value when the key already exists. */
    void put(K key, V value) {
        int i = indexOf(key);
        for (Entry<K, V> e = buckets[i]; e != null; e = e.next) {
            if (e.key.equals(key)) {
                e.value = value;
                return;
            }
        }
        if (buckets[i] != null) {
            collisions++; // another key shares this slot, so the new entry is chained
        }
        buckets[i] = new Entry<>(key, value, buckets[i]);
        size++;
        if (loadFactor() > 0.75) {
            resize();
        }
    }

    V get(K key) {
        for (Entry<K, V> e = buckets[indexOf(key)]; e != null; e = e.next) {
            if (e.key.equals(key)) {
                return e.value;
            }
        }
        return null;
    }

    boolean containsKey(K key) {
        return get(key) != null;
    }

    V remove(K key) {
        int i = indexOf(key);
        Entry<K, V> prev = null;
        Entry<K, V> e = buckets[i];
        while (e != null) {
            if (e.key.equals(key)) {
                if (prev == null) {
                    buckets[i] = e.next;
                } else {
                    prev.next = e.next;
                }
                size--;
                return e.value;
            }
            prev = e;
            e = e.next;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void resize() {
        Entry<K, V>[] old = buckets;
        int savedCollisions = collisions;
        buckets = (Entry<K, V>[]) new Entry[old.length * 2];
        size = 0;
        for (Entry<K, V> head : old) {
            for (Entry<K, V> e = head; e != null; e = e.next) {
                put(e.key, e.value);
            }
        }
        collisions = savedCollisions;
    }

    List<K> keysInSlot(int index) {
        List<K> keys = new ArrayList<>();
        for (Entry<K, V> e = buckets[index]; e != null; e = e.next) {
            keys.add(e.key);
        }
        return keys;
    }

    List<V> values() {
        List<V> out = new ArrayList<>();
        for (Entry<K, V> head : buckets) {
            for (Entry<K, V> e = head; e != null; e = e.next) {
                out.add(e.value);
            }
        }
        return out;
    }

    int size() {
        return size;
    }

    int capacity() {
        return buckets.length;
    }

    int collisionCount() {
        return collisions;
    }

    double loadFactor() {
        return (double) size / buckets.length;
    }
}

/* ===================================================================== */
/*                       TREE  (academic structure)                      */
/* ===================================================================== */

class AcademicNode {
    final String label;
    final String type;
    final List<AcademicNode> children = new ArrayList<>();

    AcademicNode(String label, String type) {
        this.label = label;
        this.type = type;
    }

    @Override
    public String toString() {
        return label;
    }
}

class AcademicTree {
    private final AcademicNode root;

    AcademicTree(String rootLabel) {
        root = new AcademicNode(rootLabel, "Root");
    }

    AcademicNode getRoot() {
        return root;
    }

    void addChild(AcademicNode parent, String label, String type) {
        parent.children.add(new AcademicNode(label, type));
    }

    /** Case-insensitive partial match, breadth-first. */
    List<AcademicNode> search(String text) {
        List<AcademicNode> hits = new ArrayList<>();
        String needle = text.trim().toLowerCase();
        if (needle.isEmpty()) {
            return hits;
        }
        for (AcademicNode n : allNodes()) {
            if (n.label.toLowerCase().contains(needle)) {
                hits.add(n);
            }
        }
        return hits;
    }

    /** Every node keyed by its full path, e.g. "Academic Programs > BS Computer Science". */
    Map<String, AcademicNode> index() {
        Map<String, AcademicNode> out = new LinkedHashMap<>();
        indexInto(root, new ArrayList<>(), out);
        return out;
    }

    private void indexInto(AcademicNode n, List<String> path, Map<String, AcademicNode> out) {
        path.add(n.label);
        out.put(pathKey(path), n);
        for (AcademicNode c : n.children) {
            indexInto(c, path, out);
        }
        path.remove(path.size() - 1);
    }

    static String pathKey(List<String> path) {
        return String.join(" > ", path);
    }

    List<String> pathTo(AcademicNode target) {
        List<String> path = new ArrayList<>();
        collectPath(root, target, path);
        return path;
    }

    private boolean collectPath(AcademicNode n, AcademicNode target, List<String> path) {
        path.add(n.label);
        if (n == target) {
            return true;
        }
        for (AcademicNode c : n.children) {
            if (collectPath(c, target, path)) {
                return true;
            }
        }
        path.remove(path.size() - 1);
        return false;
    }

    /* ---- traversals ---- */

    List<String> preorder() {
        List<String> out = new ArrayList<>();
        preorder(root, out);
        return out;
    }

    private void preorder(AcademicNode n, List<String> out) {
        out.add(n.label);
        for (AcademicNode c : n.children) {
            preorder(c, out);
        }
    }

    List<String> postorder() {
        List<String> out = new ArrayList<>();
        postorder(root, out);
        return out;
    }

    private void postorder(AcademicNode n, List<String> out) {
        for (AcademicNode c : n.children) {
            postorder(c, out);
        }
        out.add(n.label);
    }

    List<String> levelOrder() {
        List<String> out = new ArrayList<>();
        for (AcademicNode n : allNodes()) {
            out.add(n.label);
        }
        return out;
    }

    /* ---- helpers ---- */

    List<AcademicNode> allNodes() {
        List<AcademicNode> out = new ArrayList<>();
        Deque<AcademicNode> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            AcademicNode n = queue.poll();
            out.add(n);
            queue.addAll(n.children);
        }
        return out;
    }

    int countType(String type) {
        int count = 0;
        for (AcademicNode n : allNodes()) {
            if (n.type.equals(type)) {
                count++;
            }
        }
        return count;
    }

    /** Text drawing of the whole tree with branch connectors. */
    String render() {
        StringBuilder sb = new StringBuilder(root.label).append('\n');
        renderChildren(root, "", sb);
        return sb.toString();
    }

    private void renderChildren(AcademicNode n, String prefix, StringBuilder sb) {
        for (int i = 0; i < n.children.size(); i++) {
            AcademicNode c = n.children.get(i);
            boolean last = i == n.children.size() - 1;
            sb.append(prefix).append(last ? "`-- " : "|-- ").append(c.label).append('\n');
            renderChildren(c, prefix + (last ? "    " : "|   "), sb);
        }
    }
}

/* ===================================================================== */
/*                 GRAPH  (subject prerequisites, directed)              */
/* ===================================================================== */

class CourseGraph {
    private final Map<String, Subject> subjects = new LinkedHashMap<>();
    /** Outgoing edges: prerequisite -> the courses it unlocks. */
    private final Map<String, Set<String>> unlocks = new LinkedHashMap<>();
    /** Incoming edges: course -> its direct prerequisites. */
    private final Map<String, Set<String>> requires = new LinkedHashMap<>();
    private int edgeCount;

    boolean addSubject(String code, String title, int units) {
        if (subjects.containsKey(code)) {
            return false;
        }
        subjects.put(code, new Subject(code, title, units));
        unlocks.put(code, new LinkedHashSet<>());
        requires.put(code, new LinkedHashSet<>());
        return true;
    }

    boolean hasSubject(String code) {
        return subjects.containsKey(code);
    }

    Subject subject(String code) {
        return subjects.get(code);
    }

    Set<String> directPrerequisites(String code) {
        return new LinkedHashSet<>(requires.get(code));
    }

    Set<String> directUnlocks(String code) {
        return new LinkedHashSet<>(unlocks.get(code));
    }

    List<String> codes() {
        return new ArrayList<>(subjects.keySet());
    }

    int vertexCount() {
        return subjects.size();
    }

    int edgeCount() {
        return edgeCount;
    }

    /** Adds the directed edge prereq -> course; rejects unknown subjects, self loops, duplicates and cycles. */
    void addPrerequisite(String prereq, String course) {
        if (!hasSubject(prereq) || !hasSubject(course)) {
            throw new IllegalArgumentException("Both subjects must exist first.");
        }
        if (prereq.equals(course)) {
            throw new IllegalArgumentException("A subject cannot be its own prerequisite.");
        }
        if (unlocks.get(prereq).contains(course)) {
            throw new IllegalArgumentException(prereq + " is already a prerequisite of " + course + ".");
        }
        if (!findPath(course, prereq).isEmpty()) {
            throw new IllegalArgumentException("That link would create a loop, because " + course
                    + " already leads to " + prereq + ".");
        }
        unlocks.get(prereq).add(course);
        requires.get(course).add(prereq);
        edgeCount++;
    }

    /** Breadth-first search along unlock edges. */
    List<String> bfs(String start) {
        List<String> order = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            String v = queue.poll();
            order.add(v);
            for (String w : unlocks.get(v)) {
                if (seen.add(w)) {
                    queue.add(w);
                }
            }
        }
        return order;
    }

    /** Depth-first search along unlock edges. */
    List<String> dfs(String start) {
        List<String> order = new ArrayList<>();
        dfs(start, new HashSet<>(), order);
        return order;
    }

    private void dfs(String v, Set<String> seen, List<String> order) {
        if (!seen.add(v)) {
            return;
        }
        order.add(v);
        for (String w : unlocks.get(v)) {
            dfs(w, seen, order);
        }
    }

    /** Shortest route from one subject to another along unlock edges (empty if none). */
    List<String> findPath(String from, String to) {
        Map<String, String> parent = new HashMap<>();
        Set<String> seen = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(from);
        seen.add(from);
        while (!queue.isEmpty()) {
            String v = queue.poll();
            if (v.equals(to)) {
                LinkedList<String> path = new LinkedList<>();
                for (String c = to; c != null; c = parent.get(c)) {
                    path.addFirst(c);
                }
                return path;
            }
            for (String w : unlocks.get(v)) {
                if (seen.add(w)) {
                    parent.put(w, v);
                    queue.add(w);
                }
            }
        }
        return new ArrayList<>();
    }

    /** Kahn's algorithm: an order in which every course comes after its prerequisites. */
    List<String> topologicalOrder() {
        Map<String, Integer> indegree = new HashMap<>();
        for (String c : subjects.keySet()) {
            indegree.put(c, requires.get(c).size());
        }
        Deque<String> ready = new ArrayDeque<>();
        for (String c : subjects.keySet()) {
            if (indegree.get(c) == 0) {
                ready.add(c);
            }
        }
        List<String> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            String v = ready.poll();
            order.add(v);
            for (String w : unlocks.get(v)) {
                int remaining = indegree.get(w) - 1;
                indegree.put(w, remaining);
                if (remaining == 0) {
                    ready.add(w);
                }
            }
        }
        return order;
    }

    /** Every subject needed before the given course, directly or indirectly. */
    Set<String> allPrerequisites(String course) {
        Set<String> result = new LinkedHashSet<>();
        Deque<String> stack = new ArrayDeque<>(requires.get(course));
        while (!stack.isEmpty()) {
            String p = stack.pop();
            if (result.add(p)) {
                stack.addAll(requires.get(p));
            }
        }
        return result;
    }

    List<String> missingPrerequisites(String course, Set<String> completed) {
        List<String> missing = new ArrayList<>();
        for (String p : allPrerequisites(course)) {
            if (!completed.contains(p)) {
                missing.add(p);
            }
        }
        return missing;
    }

    String describe() {
        StringBuilder sb = new StringBuilder();
        for (String c : subjects.keySet()) {
            Subject s = subjects.get(c);
            Set<String> pre = requires.get(c);
            Set<String> out = unlocks.get(c);
            sb.append(c).append("  ").append(s.title).append('\n');
            sb.append("    needs:    ").append(pre.isEmpty() ? "nothing" : String.join(", ", pre)).append('\n');
            sb.append("    unlocks:  ").append(out.isEmpty() ? "nothing" : String.join(", ", out)).append("\n\n");
        }
        return sb.toString();
    }
}

/* ===================================================================== */
/*                              UI THEME & WIDGETS                       */
/* ===================================================================== */

final class Theme {
    static final Color BG = new Color(0xF3F5FA);
    static final Color SIDEBAR = new Color(0x1E1B4B);
    static final Color NAV_HOVER = new Color(0x312E81);
    static final Color NAV_TEXT = new Color(0xC7D2FE);
    static final Color ACCENT = new Color(0x4F46E5);
    static final Color ACCENT_SOFT = new Color(0xEEF2FF);
    static final Color CARD = Color.WHITE;
    static final Color SURFACE = new Color(0xF8FAFC);
    static final Color TEXT = new Color(0x0F172A);
    static final Color MUTED = new Color(0x64748B);
    static final Color MUTED_LIGHT = new Color(0x9CA3AF);
    static final Color BORDER = new Color(0xE2E8F0);
    static final Color GREEN = new Color(0x059669);
    static final Color ROSE = new Color(0xE11D48);
    static final Color SKY = new Color(0x0284C7);
    static final Color AMBER = new Color(0xD97706);
    static final Color SKY_SOFT = new Color(0xE0F2FE);
    static final Color SKY_TEXT = new Color(0x0369A1);
    static final Color GREEN_SOFT = new Color(0xD1FAE5);
    static final Color GREEN_TEXT = new Color(0x047857);
    static final Color AMBER_SOFT = new Color(0xFEF3C7);
    static final Color AMBER_TEXT = new Color(0xB45309);
    static final Color AMBER_BG = new Color(0xFFFBEB);
    static final Color AMBER_EDGE = new Color(0xFCD34D);

    private static final String FAMILY = Arrays.asList(
            GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
            .contains("Segoe UI") ? "Segoe UI" : Font.SANS_SERIF;

    static final Font TITLE = new Font(FAMILY, Font.BOLD, 26);
    static final Font HEADING = new Font(FAMILY, Font.BOLD, 15);
    static final Font BODY = new Font(FAMILY, Font.PLAIN, 13);
    static final Font SMALL = new Font(FAMILY, Font.PLAIN, 12);
    static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 13);

    private Theme() {
    }

    static JLabel heading(String text) {
        JLabel l = new JLabel(text);
        l.setFont(HEADING);
        l.setForeground(TEXT);
        return l;
    }

    static JLabel muted(String text) {
        JLabel l = new JLabel(text);
        l.setFont(SMALL);
        l.setForeground(MUTED);
        return l;
    }

    static JTextField field(int columns, String hint) {
        JTextField f = new HintField(columns, hint);
        style(f);
        return f;
    }

    static void style(JComponent c) {
        c.setFont(BODY);
        c.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
    }

    static JTextArea textArea(boolean mono) {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(mono ? MONO : BODY);
        area.setForeground(TEXT);
        area.setBackground(SURFACE);
        area.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        area.setLineWrap(!mono);
        area.setWrapStyleWord(true);
        return area;
    }

    static JScrollPane scroll(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
        sp.getViewport().setBackground(SURFACE);
        sp.getVerticalScrollBar().setUnitIncrement(12);
        return sp;
    }

    static void styleTable(JTable t) {
        t.setFont(BODY);
        t.setBackground(CARD);
        t.setRowHeight(48);
        t.setShowGrid(false);
        t.setIntercellSpacing(new Dimension(0, 0));
        t.setSelectionBackground(ACCENT_SOFT);
        t.setSelectionForeground(TEXT);
        JTableHeader header = t.getTableHeader();
        header.setPreferredSize(new Dimension(0, 42));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setReorderingAllowed(false);
        header.setDefaultRenderer((table, value, isSelected, hasFocus, row, column) -> {
            JLabel label = new JLabel(value == null ? "" : value.toString());
            label.setFont(SMALL.deriveFont(Font.BOLD, 12f));
            label.setForeground(MUTED);
            label.setBackground(CARD);
            label.setOpaque(true);
            label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            return label;
        });
    }
}

/** Text field that shows a faint hint while it is empty. */
class HintField extends JTextField {
    private final String hint;

    HintField(int columns, String hint) {
        super(columns);
        this.hint = hint;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (getText().isEmpty() && !hint.isEmpty()) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            g2.setColor(Theme.MUTED_LIGHT);
            Insets in = getInsets();
            FontMetrics fm = g2.getFontMetrics();
            int y = (getHeight() + fm.getAscent() - fm.getDescent()) / 2;
            g2.drawString(hint, in.left, y);
            g2.dispose();
        }
    }
}

/** White rounded card with a hairline border. */
class RoundedPanel extends JPanel {
    RoundedPanel(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth() - 1;
        int h = getHeight() - 1;
        g2.setColor(Theme.CARD);
        g2.fillRoundRect(0, 0, w, h, 20, 20);
        g2.setColor(Theme.BORDER);
        g2.drawRoundRect(0, 0, w, h, 20, 20);
        g2.dispose();
        super.paintComponent(g);
    }
}

/** Rounded, colored action button with hover and press feedback. */
class PillButton extends JButton {
    private final Color base;

    PillButton(String text, Color base, String tooltip) {
        super(text);
        this.base = base;
        setToolTipText(tooltip);
        setForeground(Color.WHITE);
        setFont(Theme.HEADING.deriveFont(13f));
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Color c = base;
        if (getModel().isPressed()) {
            c = base.darker();
        } else if (getModel().isRollover()) {
            c = base.brighter();
        }
        g2.setColor(isEnabled() ? c : Theme.BORDER);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
        g2.dispose();
        super.paintComponent(g);
    }
}

/** Soft chevron used for expand and collapse, in place of folder-style handles. */
class ChevronIcon implements Icon {
    private final boolean expanded;

    ChevronIcon(boolean expanded) {
        this.expanded = expanded;
    }

    @Override
    public int getIconWidth() {
        return 12;
    }

    @Override
    public int getIconHeight() {
        return 12;
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(Theme.MUTED);
        g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (expanded) {
            g2.drawLine(x + 2, y + 4, x + 6, y + 8);
            g2.drawLine(x + 6, y + 8, x + 10, y + 4);
        } else {
            g2.drawLine(x + 4, y + 2, x + 8, y + 6);
            g2.drawLine(x + 8, y + 6, x + 4, y + 10);
        }
        g2.dispose();
    }
}

/** Flat tree row: a colored dot per level and a label. No folder or file icons. */
class AcademicTreeCell extends JPanel implements TreeCellRenderer {
    private String text = "";
    private Color dotColor = Theme.MUTED;
    private boolean selected;

    AcademicTreeCell() {
        setOpaque(false);
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel,
                                                  boolean expanded, boolean leaf, int row, boolean hasFocus) {
        text = String.valueOf(value);
        selected = sel;
        String type = "";
        if (value instanceof DefaultMutableTreeNode) {
            Object user = ((DefaultMutableTreeNode) value).getUserObject();
            if (user instanceof AcademicNode) {
                type = ((AcademicNode) user).type;
            }
        }
        boolean bold = true;
        switch (type) {
            case "Root":
                dotColor = Theme.TEXT;
                break;
            case "Program":
                dotColor = Theme.ACCENT;
                break;
            case "Year Level":
                dotColor = Theme.SKY;
                break;
            default:
                dotColor = Theme.GREEN;
                bold = false;
                break;
        }
        setFont(bold ? Theme.BODY.deriveFont(Font.BOLD, 14f) : Theme.BODY.deriveFont(13f));
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int h = getHeight();
        int cy = h / 2;
        if (selected) {
            g2.setColor(Theme.ACCENT_SOFT);
            g2.fillRoundRect(0, 3, getWidth() - 4, h - 6, 12, 12);
        }
        g2.setColor(dotColor);
        g2.fillOval(8, cy - 4, 8, 8);
        g2.setFont(getFont());
        g2.setColor(Theme.TEXT);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, 24, cy + (fm.getAscent() - fm.getDescent()) / 2);
        g2.dispose();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(24 + fm.stringWidth(text) + 16, 36);
    }
}

/** Small rounded label used as a badge or a link chip. */
class Chip extends JLabel {
    private final Color background;

    Chip(String text, Color background, Color foreground, boolean bold) {
        super(text);
        this.background = background;
        setForeground(foreground);
        setFont(bold ? Theme.BODY.deriveFont(Font.BOLD, 12f) : Theme.SMALL);
        setBorder(BorderFactory.createEmptyBorder(3, 9, 3, 9));
        setOpaque(false);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(background);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
        g2.dispose();
        super.paintComponent(g);
    }
}

/** One subject as a card: code badge, title, units, and its needs and unlocks as chips. */
class CourseCard extends RoundedPanel {

    CourseCard(Subject s, Set<String> needs, Set<String> unlocks) {
        super(new BorderLayout(0, 12));
        setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));

        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        top.add(new Chip(s.code, Theme.ACCENT_SOFT, Theme.ACCENT, true), BorderLayout.WEST);
        JLabel title = new JLabel(s.title);
        title.setFont(Theme.BODY.deriveFont(Font.BOLD, 14f));
        title.setForeground(Theme.TEXT);
        top.add(title, BorderLayout.CENTER);
        top.add(Theme.muted(s.units + (s.units == 1 ? " unit" : " units")), BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JPanel rows = new JPanel(new GridLayout(2, 1, 0, 8));
        rows.setOpaque(false);
        rows.add(chipRow("Needs", needs, Theme.SKY_SOFT, Theme.SKY_TEXT));
        rows.add(chipRow("Unlocks", unlocks, Theme.GREEN_SOFT, Theme.GREEN_TEXT));
        add(rows, BorderLayout.CENTER);
    }

    private static JPanel chipRow(String label, Set<String> codes, Color background, Color foreground) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        JLabel name = Theme.muted(label);
        name.setPreferredSize(new Dimension(64, name.getPreferredSize().height));
        row.add(name, BorderLayout.WEST);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chips.setOpaque(false);
        if (codes.isEmpty()) {
            chips.add(new Chip("none", Theme.BG, Theme.MUTED, false));
        } else {
            for (String code : codes) {
                chips.add(new Chip(code, background, foreground, true));
            }
        }
        row.add(chips, BorderLayout.CENTER);
        return row;
    }
}

/** One storage slot as a rounded tile listing the student IDs stored in it. */
class SlotTile extends JPanel {
    private final Color fill;
    private final Color edge;

    SlotTile(int index, List<String> ids, boolean shared, boolean found) {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        fill = found ? Theme.ACCENT : (shared ? Theme.AMBER_BG : Theme.CARD);
        edge = found ? Theme.ACCENT : (shared ? Theme.AMBER_EDGE : Theme.BORDER);

        JLabel number = new JLabel(String.format("Slot %02d", index));
        number.setFont(Theme.SMALL.deriveFont(Font.BOLD));
        number.setForeground(found ? new Color(0xE0E7FF) : Theme.MUTED);
        number.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(number);
        add(Box.createVerticalStrut(8));

        if (ids.isEmpty()) {
            JLabel empty = Theme.muted("Empty");
            empty.setForeground(Theme.MUTED_LIGHT);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(empty);
        } else {
            for (String id : ids) {
                Chip chip;
                if (found) {
                    chip = new Chip(id, Color.WHITE, Theme.ACCENT, true);
                } else if (shared) {
                    chip = new Chip(id, Theme.AMBER_SOFT, Theme.AMBER_TEXT, true);
                } else {
                    chip = new Chip(id, Theme.SKY_SOFT, Theme.SKY_TEXT, true);
                }
                chip.setAlignmentX(Component.LEFT_ALIGNMENT);
                add(chip);
                add(Box.createVerticalStrut(5));
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth() - 1;
        int h = getHeight() - 1;
        g2.setColor(fill);
        g2.fillRoundRect(0, 0, w, h, 18, 18);
        g2.setColor(edge);
        g2.drawRoundRect(0, 0, w, h, 18, 18);
        g2.dispose();
        super.paintComponent(g);
    }
}

/** Student table cells: chips for ID, year and subject count; plain text for name and program. */
class StudentCellRenderer extends JPanel implements TableCellRenderer {

    StudentCellRenderer() {
        super(new BorderLayout());
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(0, 14, 0, 14)));
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        String text = value == null ? "" : value.toString();
        removeAll();
        setBackground(isSelected ? Theme.ACCENT_SOFT : Theme.CARD);

        Component content;
        switch (column) {
            case 0:
                content = pill(new Chip(text, Theme.SKY_SOFT, Theme.SKY_TEXT, true));
                break;
            case 1:
                content = plain(text, Theme.TEXT, true);
                break;
            case 2:
                content = plain(text, Theme.MUTED, false);
                break;
            case 3:
                content = pill(new Chip(text, Theme.GREEN_SOFT, Theme.GREEN_TEXT, true));
                break;
            default:
                content = completedContent(text);
                break;
        }
        add(content, BorderLayout.CENTER);
        return this;
    }

    private static Component completedContent(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return plain("None", Theme.MUTED_LIGHT, false);
        }
        int count = trimmed.split(",").length;
        String label = count + (count == 1 ? " subject" : " subjects");
        return pill(new Chip(label, Theme.ACCENT_SOFT, Theme.ACCENT, true));
    }

    private static Component pill(Component chip) {
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        holder.setOpaque(false);
        holder.add(chip);
        return holder;
    }

    private static Component plain(String text, Color color, boolean bold) {
        JLabel label = new JLabel(text);
        label.setFont(bold ? Theme.BODY.deriveFont(Font.BOLD) : Theme.BODY);
        label.setForeground(color);
        return label;
    }
}

/** Sidebar navigation item with a highlighted active state. */
class NavButton extends JButton {
    final String key;
    private boolean active;

    NavButton(String text, String key) {
        super(text);
        this.key = key;
        setHorizontalAlignment(SwingConstants.LEFT);
        setFont(Theme.BODY.deriveFont(Font.BOLD, 14f));
        setForeground(Theme.NAV_TEXT);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBorder(BorderFactory.createEmptyBorder(11, 18, 11, 18));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    void setActive(boolean value) {
        active = value;
        setForeground(value ? Color.WHITE : Theme.NAV_TEXT);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (active || getModel().isRollover()) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(active ? Theme.ACCENT : Theme.NAV_HOVER);
            g2.fillRoundRect(8, 0, getWidth() - 16, getHeight(), 12, 12);
            g2.dispose();
        }
        super.paintComponent(g);
    }
}

/* ===================================================================== */
/*                               MAIN WINDOW                             */
/* ===================================================================== */

class MainFrame extends JFrame {

    private static final Path DATA_FILE = Paths.get(System.getProperty("user.home"), "EduTrack", "student_records.txt");

    private final HashTable<String, Student> students = new HashTable<>(16);
    private final AcademicTree academics = new AcademicTree("Academic Programs");
    private final CourseGraph courses = new CourseGraph();

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final List<NavButton> navButtons = new ArrayList<>();
    private final List<JComboBox<String>> subjectBoxes = new ArrayList<>();
    private final JLabel statusLabel = Theme.muted(" ");

    /** The student currently loaded in the form, or null when the form is for a new student. */
    private String editingId;
    private int skippedLines;

    // Dashboard
    private JLabel statStudents;
    private JLabel statPrograms;
    private JLabel statSubjects;
    private JLabel statLinks;
    private JPanel dashboardView;

    // Students
    private JTextField fId;
    private JTextField fFirst;
    private JTextField fLast;
    private JTextField fCompleted;
    private JTextField studentFilter;
    private JComboBox<String> fProgram;
    private JComboBox<Integer> fYear;
    private DefaultTableModel studentModel;
    private TableRowSorter<DefaultTableModel> studentSorter;
    private JTable studentTable;

    // Academic tree
    private DefaultTreeModel treeModel;
    private JTree treeView;
    private JComboBox<String> parentBox;
    private JTextField fNewNode;
    private JTextField fTreeSearch;
    private JComboBox<String> viewBox;
    private JTextArea treeOutput;

    // Search
    private JTextField fSearchId;
    private JTextArea searchResult;
    private JPanel slotGrid;
    private JPanel slotStatsRow;

    // Prerequisites
    private JTextField fCode;
    private JTextField fTitle;
    private JTextField fUnits;
    private JTextField fEligibilityId;
    private JComboBox<String> cbA;
    private JComboBox<String> cbB;
    private JTextArea graphOutput;
    private JPanel courseList;
    private JPanel resultsHost;
    private CardLayout resultsCards;

    MainFrame() {
        super("EduTrack - Student Course & Prerequisite Manager");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1240, 800);
        setMinimumSize(new Dimension(1080, 700));
        setLocationRelativeTo(null);

        seedCurriculum();
        seedAcademicTree();
        loadStudents();

        setLayout(new BorderLayout());
        getContentPane().setBackground(Theme.BG);
        add(buildSidebar(), BorderLayout.WEST);

        content.setBackground(Theme.BG);
        content.add(buildDashboard(), "dashboard");
        content.add(buildStudents(), "students");
        content.add(buildTree(), "tree");
        content.add(buildSearch(), "search");
        content.add(buildPrerequisites(), "prerequisites");
        add(content, BorderLayout.CENTER);

        JPanel status = new JPanel(new BorderLayout());
        status.setBackground(Theme.BG);
        status.setBorder(BorderFactory.createEmptyBorder(0, 32, 14, 32));
        status.add(statusLabel, BorderLayout.WEST);
        add(status, BorderLayout.SOUTH);

        refreshAll();
        showPage("dashboard");
        if (skippedLines > 0) {
            setStatus("Skipped " + skippedLines + " unreadable line(s) in the saved student file.");
        }
    }

    /* ------------------------------ navigation ------------------------------ */

    private JPanel buildSidebar() {
        JPanel side = new JPanel();
        side.setBackground(Theme.SIDEBAR);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(BorderFactory.createEmptyBorder(28, 18, 24, 18));
        side.setPreferredSize(new Dimension(230, 0));

        JLabel brand = new JLabel("EduTrack");
        brand.setFont(Theme.TITLE);
        brand.setForeground(Color.WHITE);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(brand);
        side.add(Box.createVerticalStrut(34));

        String[][] pages = {
                {"dashboard", "Dashboard"},
                {"students", "Students"},
                {"tree", "Academic Tree"},
                {"search", "Search"},
                {"prerequisites", "Prerequisites"}
        };
        for (String[] p : pages) {
            NavButton nav = new NavButton(p[1], p[0]);
            nav.addActionListener(e -> showPage(nav.key));
            navButtons.add(nav);
            side.add(nav);
            side.add(Box.createVerticalStrut(6));
        }
        side.add(Box.createVerticalGlue());
        return side;
    }

    private void showPage(String key) {
        for (NavButton b : navButtons) {
            b.setActive(b.key.equals(key));
        }
        cards.show(content, key);
    }

    private JPanel pageShell(String title) {
        JPanel page = new JPanel(new BorderLayout(0, 20));
        page.setBackground(Theme.BG);
        page.setBorder(BorderFactory.createEmptyBorder(28, 32, 12, 32));
        JLabel t = new JLabel(title);
        t.setFont(Theme.TITLE);
        t.setForeground(Theme.TEXT);
        page.add(t, BorderLayout.NORTH);
        return page;
    }

    private static JScrollPane plainScroll(JComponent view) {
        JScrollPane sp = new JScrollPane(view);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    /* ------------------------------- dashboard ------------------------------- */

    private JPanel buildDashboard() {
        JPanel page = pageShell("Dashboard");
        JPanel body = new JPanel(new BorderLayout(0, 18));
        body.setOpaque(false);

        JPanel stats = new JPanel(new GridLayout(1, 4, 16, 0));
        stats.setOpaque(false);
        statStudents = statCard(stats, "Students", Theme.ACCENT);
        statPrograms = statCard(stats, "Programs", Theme.SKY);
        statSubjects = statCard(stats, "Subjects", Theme.GREEN);
        statLinks = statCard(stats, "Prerequisite links", Theme.AMBER);
        body.add(stats, BorderLayout.NORTH);

        RoundedPanel panel = new RoundedPanel(new BorderLayout(0, 12));
        panel.add(Theme.heading("Overview"), BorderLayout.NORTH);
        dashboardView = new JPanel(new GridBagLayout());
        dashboardView.setBackground(Theme.SURFACE);
        dashboardView.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(Theme.scroll(dashboardView), BorderLayout.CENTER);
        body.add(panel, BorderLayout.CENTER);

        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JLabel statCard(JPanel row, String title, Color color) {
        RoundedPanel card = new RoundedPanel(new GridLayout(2, 1, 0, 2));
        JLabel value = new JLabel("0");
        value.setFont(Theme.TITLE.deriveFont(34f));
        value.setForeground(color);
        card.add(value);
        card.add(Theme.muted(title));
        row.add(card);
        return value;
    }

    private void refreshDashboard() {
        statStudents.setText(String.valueOf(students.size()));
        statPrograms.setText(String.valueOf(academics.countType("Program")));
        statSubjects.setText(String.valueOf(courses.vertexCount()));
        statLinks.setText(String.valueOf(courses.edgeCount()));

        List<JComponent> items = new ArrayList<>();
        for (AcademicNode program : academics.getRoot().children) {
            if ("Program".equals(program.type)) {
                items.add(programCard(program));
            }
        }
        items.add(orderCard());
        stackVertically(dashboardView, items);
    }

    private static void stackVertically(JPanel container, List<JComponent> items) {
        container.removeAll();
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        g.insets = new Insets(0, 0, 14, 0);
        int row = 0;
        for (JComponent item : items) {
            g.gridy = row++;
            container.add(item, g);
        }
        g.gridy = row;
        g.weighty = 1;
        g.insets = new Insets(0, 0, 0, 0);
        JPanel filler = new JPanel();
        filler.setOpaque(false);
        container.add(filler, g);
        container.revalidate();
        container.repaint();
    }

    /** A program as a card: its name, then one row per year level with subject chips. */
    private JComponent programCard(AcademicNode program) {
        RoundedPanel card = new RoundedPanel(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JLabel name = new JLabel(program.label);
        name.setFont(Theme.BODY.deriveFont(Font.BOLD, 15f));
        name.setForeground(Theme.TEXT);
        card.add(name, BorderLayout.NORTH);

        JPanel years = new JPanel(new GridLayout(0, 1, 0, 10));
        years.setOpaque(false);
        for (AcademicNode year : program.children) {
            years.add(yearRow(year));
        }
        card.add(years, BorderLayout.CENTER);
        return card;
    }

    private static JComponent yearRow(AcademicNode year) {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);

        JLabel label = Theme.muted(year.label);
        label.setFont(Theme.SMALL.deriveFont(Font.BOLD));
        label.setPreferredSize(new Dimension(140, label.getPreferredSize().height));
        row.add(label, BorderLayout.WEST);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        chips.setOpaque(false);
        for (AcademicNode subject : year.children) {
            chips.add(subjectChip(subject.label));
        }
        row.add(chips, BorderLayout.CENTER);
        return row;
    }

    /** Shows only the course code; the full label appears as a tooltip. */
    private static Chip subjectChip(String label) {
        int dash = label.indexOf(" - ");
        String code = dash > 0 ? label.substring(0, dash) : label;
        Chip chip = new Chip(code, Theme.SKY_SOFT, Theme.SKY_TEXT, true);
        chip.setToolTipText(label);
        return chip;
    }

    /** The suggested course order as numbered chips. */
    private JComponent orderCard() {
        RoundedPanel card = new RoundedPanel(new BorderLayout(0, 12));
        card.add(Theme.heading("Suggested course order"), BorderLayout.NORTH);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        chips.setOpaque(false);
        List<String> order = courses.topologicalOrder();
        for (int i = 0; i < order.size(); i++) {
            String code = order.get(i);
            Chip chip = new Chip((i + 1) + "  " + code, Theme.ACCENT_SOFT, Theme.ACCENT, true);
            Subject s = courses.subject(code);
            if (s != null) {
                chip.setToolTipText(s.title);
            }
            chips.add(chip);
        }
        card.add(chips, BorderLayout.CENTER);
        return card;
    }

    /* ------------------------------- students ------------------------------- */

    private JPanel buildStudents() {
        JPanel page = pageShell("Students");
        JPanel body = new JPanel(new BorderLayout(20, 0));
        body.setOpaque(false);
        body.add(plainScroll(buildStudentForm()), BorderLayout.WEST);
        body.add(buildStudentTable(), BorderLayout.CENTER);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel buildStudentForm() {
        RoundedPanel card = new RoundedPanel(new GridBagLayout());
        card.setPreferredSize(new Dimension(320, 0));
        GridBagConstraints g = newFormConstraints();
        card.add(Theme.heading("Student details"), g);

        fId = Theme.field(16, "e.g. 2026-0007");
        fFirst = Theme.field(16, "First name");
        fLast = Theme.field(16, "Last name");
        fCompleted = Theme.field(16, "e.g. CS101, MATH101");
        fProgram = new JComboBox<>();
        fYear = new JComboBox<>(new Integer[]{1, 2, 3, 4});

        formRow(card, g, "Student ID", fId);
        formRow(card, g, "First name", fFirst);
        formRow(card, g, "Last name", fLast);
        formRow(card, g, "Program", fProgram);
        formRow(card, g, "Year level", fYear);
        formRow(card, g, "Completed subjects", fCompleted);

        JPanel buttons = new JPanel(new GridLayout(2, 2, 8, 8));
        buttons.setOpaque(false);
        PillButton add = new PillButton("Add student", Theme.GREEN, "Create a new student record");
        add.addActionListener(e -> addStudent());
        PillButton save = new PillButton("Save changes", Theme.ACCENT, "Save edits to the selected student");
        save.addActionListener(e -> updateStudent());
        PillButton delete = new PillButton("Delete", Theme.ROSE, "Delete the selected student");
        delete.addActionListener(e -> deleteStudent());
        PillButton clear = new PillButton("Clear form", Theme.MUTED, "Start a new, empty form");
        clear.addActionListener(e -> clearStudentForm());
        buttons.add(add);
        buttons.add(save);
        buttons.add(delete);
        buttons.add(clear);

        g.gridy++;
        g.insets = new Insets(18, 0, 0, 0);
        card.add(buttons, g);

        JPanel filler = new JPanel();
        filler.setOpaque(false);
        g.gridy++;
        g.weighty = 1;
        card.add(filler, g);
        return card;
    }

    private JPanel buildStudentTable() {
        RoundedPanel card = new RoundedPanel(new BorderLayout(0, 14));

        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        top.add(Theme.heading("All students"), BorderLayout.WEST);
        studentFilter = Theme.field(18, "Search students");
        top.add(studentFilter, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);

        studentModel = new DefaultTableModel(
                new Object[]{"Student ID", "Name", "Program", "Year", "Completed"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        studentTable = new JTable(studentModel);
        Theme.styleTable(studentTable);
        studentTable.setDefaultRenderer(Object.class, new StudentCellRenderer());
        studentSorter = new TableRowSorter<>(studentModel);
        studentTable.setRowSorter(studentSorter);

        studentTable.getSelectionModel().addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) {
                return;
            }
            int row = studentTable.getSelectedRow();
            if (row >= 0) {
                loadStudentIntoForm(String.valueOf(studentTable.getValueAt(row, 0)));
            }
        });

        studentFilter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyStudentFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyStudentFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyStudentFilter();
            }
        });

        card.add(plainScroll(studentTable), BorderLayout.CENTER);
        return card;
    }

    private void applyStudentFilter() {
        String text = studentFilter.getText().trim();
        if (text.isEmpty()) {
            studentSorter.setRowFilter(null);
        } else {
            studentSorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(text)));
        }
    }

    private void refreshStudents() {
        studentModel.setRowCount(0);
        List<Student> sorted = new ArrayList<>(students.values());
        sorted.sort(Comparator.comparing((Student s) -> s.id));
        for (Student s : sorted) {
            studentModel.addRow(new Object[]{
                    s.id, s.fullName(), s.program, "Year " + s.yearLevel, s.completedText()});
        }
    }

    private void refreshPrograms() {
        Object previous = fProgram.getSelectedItem();
        fProgram.removeAllItems();
        for (AcademicNode n : academics.getRoot().children) {
            if ("Program".equals(n.type)) {
                fProgram.addItem(n.label);
            }
        }
        if (previous != null) {
            ensureProgramOption((String) previous);
            fProgram.setSelectedItem(previous);
        }
    }

    /** Makes sure a program name is in the dropdown, so an existing record never changes program silently. */
    private void ensureProgramOption(String program) {
        for (int i = 0; i < fProgram.getItemCount(); i++) {
            if (program.equals(fProgram.getItemAt(i))) {
                return;
            }
        }
        fProgram.addItem(program);
    }

    private void addStudent() {
        if (editingId != null) {
            warn("A student is loaded in the form. Click \"Clear form\" before adding a new student.");
            return;
        }
        Student s = readValidStudent();
        if (s == null) {
            return;
        }
        if (students.containsKey(s.id)) {
            warn("A student with ID " + s.id + " already exists. Select that student to edit it.");
            return;
        }
        students.put(s.id, s);
        saveStudents();
        clearStudentForm();
        refreshAll();
        setStatus("Added " + s.fullName() + " (" + s.id + ").");
    }

    private void updateStudent() {
        if (editingId == null) {
            warn("Select a student from the list first.");
            return;
        }
        Student s = readValidStudent();
        if (s == null) {
            return;
        }
        // The ID field is locked while editing, so this always updates the selected record only.
        students.put(editingId, s);
        saveStudents();
        refreshAll();
        setStatus("Saved changes for " + s.fullName() + ".");
    }

    private void deleteStudent() {
        if (editingId == null) {
            warn("Select a student from the list first.");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Delete the record for student " + editingId + "? This cannot be undone.",
                "Delete student", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        String id = editingId;
        students.remove(id);
        saveStudents();
        clearStudentForm();
        refreshAll();
        setStatus("Deleted student " + id + ".");
    }

    /** Validates the form and builds a Student, or shows a message and returns null. */
    private Student readValidStudent() {
        String id = fId.getText().trim();
        if (blank(id)) {
            warn("Enter a Student ID.");
            return null;
        }
        if (!id.matches("[A-Za-z0-9-]+")) {
            warn("Student IDs can only contain letters, numbers and dashes.");
            return null;
        }
        if (blank(fFirst.getText()) || blank(fLast.getText())) {
            warn("Enter both the first and last name.");
            return null;
        }
        if (fProgram.getSelectedItem() == null) {
            warn("There is no program yet. Add one in the Academic Tree first.");
            return null;
        }
        Set<String> codes = parseCodes(fCompleted.getText());
        List<String> unknown = new ArrayList<>();
        for (String code : codes) {
            if (!courses.hasSubject(code)) {
                unknown.add(code);
            }
        }
        if (!unknown.isEmpty()) {
            warn("These subject codes are not in the Prerequisites list: " + String.join(", ", unknown));
            return null;
        }
        Student s = new Student(id, fFirst.getText().trim(), fLast.getText().trim(),
                (String) fProgram.getSelectedItem(), (Integer) fYear.getSelectedItem());
        s.completed.addAll(codes);
        return s;
    }

    private static Set<String> parseCodes(String text) {
        Set<String> codes = new TreeSet<>();
        for (String part : text.split(",")) {
            if (!blank(part)) {
                codes.add(part.trim().toUpperCase());
            }
        }
        return codes;
    }

    private void loadStudentIntoForm(String id) {
        Student s = students.get(id);
        if (s == null) {
            return;
        }
        editingId = s.id;
        fId.setText(s.id);
        fId.setEditable(false);
        fFirst.setText(s.firstName);
        fLast.setText(s.lastName);
        ensureProgramOption(s.program);
        fProgram.setSelectedItem(s.program);
        fYear.setSelectedItem(s.yearLevel);
        fCompleted.setText(s.completedText());
    }

    private void clearStudentForm() {
        editingId = null;
        fId.setEditable(true);
        fId.setText("");
        fFirst.setText("");
        fLast.setText("");
        fCompleted.setText("");
        if (fProgram.getItemCount() > 0) {
            fProgram.setSelectedIndex(0);
        }
        fYear.setSelectedIndex(0);
        studentTable.clearSelection();
    }

    /* ----------------------- saved data (plain text file) ----------------------- */

    private void loadStudents() {
        if (!Files.exists(DATA_FILE)) {
            seedStudents();
            saveStudents();
            return;
        }
        try {
            for (String line : Files.readAllLines(DATA_FILE, StandardCharsets.UTF_8)) {
                if (blank(line)) {
                    continue;
                }
                Student s = parseStudentLine(line);
                if (s == null) {
                    skippedLines++;
                } else {
                    students.put(s.id, s);
                }
            }
        } catch (IOException ex) {
            warn("Could not read the saved student file:\n" + ex.getMessage());
        }
    }

    /** Parses one saved line; returns null (instead of throwing) when the line is damaged. */
    private static Student parseStudentLine(String line) {
        String[] p = line.split("\\|", -1);
        if (p.length < 5) {
            return null;
        }
        try {
            Student s = new Student(p[0].trim(), p[1].trim(), p[2].trim(), p[3].trim(),
                    Integer.parseInt(p[4].trim()));
            if (p.length > 5) {
                s.completed.addAll(parseCodes(p[5]));
            }
            return s.id.isEmpty() ? null : s;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void saveStudents() {
        List<String> lines = new ArrayList<>();
        for (Student s : students.values()) {
            lines.add(String.join("|", s.id, s.firstName, s.lastName, s.program,
                    String.valueOf(s.yearLevel), s.completedText()));
        }
        try {
            Files.createDirectories(DATA_FILE.getParent());
            Files.write(DATA_FILE, lines, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            warn("Could not save student records:\n" + ex.getMessage());
        }
    }

    private void seedStudents() {
        seed("2026-0001", "Maria", "Santos", "BS Computer Science", 2, "CS101", "MATH101");
        seed("2026-0002", "Juan", "Dela Cruz", "BS Computer Science", 1);
        seed("2026-0003", "Ana", "Reyes", "BS Information Technology", 2, "IT101", "MATH101");
        seed("2026-0004", "Ramon", "Cruz", "BS Computer Science", 3,
                "CS101", "CS102", "MATH101", "CS202", "MATH201");
        seed("2026-0005", "Liza", "Tan", "BS Information Technology", 1);
        seed("2026-0006", "Carlo", "Bautista", "BS Computer Science", 4,
                "CS101", "CS102", "CS201", "MATH101", "MATH201", "CS202", "CS301", "CS302");
    }

    private void seed(String id, String first, String last, String program, int year, String... done) {
        Student s = new Student(id, first, last, program, year);
        s.completed.addAll(Arrays.asList(done));
        students.put(id, s);
    }

    /* ------------------------------- academic tree ------------------------------- */

    private JPanel buildTree() {
        JPanel page = pageShell("Academic Tree");
        JPanel body = new JPanel(new GridLayout(1, 2, 20, 0));
        body.setOpaque(false);

        RoundedPanel left = new RoundedPanel(new BorderLayout(0, 14));
        left.add(Theme.heading("Structure"), BorderLayout.NORTH);
        UIManager.put("Tree.expandedIcon", new ChevronIcon(true));
        UIManager.put("Tree.collapsedIcon", new ChevronIcon(false));
        UIManager.put("Tree.selectionBackground", Theme.ACCENT_SOFT);
        UIManager.put("Tree.selectionBorderColor", Theme.ACCENT_SOFT);
        treeModel = new DefaultTreeModel(new DefaultMutableTreeNode(academics.getRoot()));
        treeView = new JTree(treeModel);
        treeView.setUI(new BasicTreeUI());
        treeView.putClientProperty("JTree.lineStyle", "None");
        treeView.setCellRenderer(new AcademicTreeCell());
        treeView.setRowHeight(36);
        treeView.setBackground(Theme.SURFACE);
        treeView.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        treeView.addTreeSelectionListener(e -> onTreeSelection());
        left.add(Theme.scroll(treeView), BorderLayout.CENTER);
        body.add(left);

        RoundedPanel right = new RoundedPanel(new GridBagLayout());
        GridBagConstraints g = newFormConstraints();
        right.add(Theme.heading("Add to the tree"), g);

        parentBox = new JComboBox<>();
        parentBox.setToolTipText("Choose where the new item goes. You can also click an item in the tree.");
        fNewNode = Theme.field(16, "e.g. CS401 - Capstone Project");
        fNewNode.addActionListener(e -> addTreeNode());
        formRow(right, g, "Add under", parentBox);
        formRow(right, g, "Name", fNewNode);

        PillButton addNode = new PillButton("Add", Theme.GREEN, "Add the new item under the chosen place");
        addNode.addActionListener(e -> addTreeNode());
        g.gridy++;
        g.insets = new Insets(12, 0, 0, 0);
        right.add(addNode, g);

        g.gridy++;
        g.insets = new Insets(26, 0, 0, 0);
        right.add(Theme.heading("Search and view"), g);

        fTreeSearch = Theme.field(16, "Type part of a name");
        fTreeSearch.addActionListener(e -> searchTree());
        formRow(right, g, "Search", fTreeSearch);
        viewBox = new JComboBox<>(new String[]{"Full structure", "Preorder", "Postorder", "Level order"});
        formRow(right, g, "View", viewBox);

        JPanel actions = new JPanel(new GridLayout(1, 2, 10, 0));
        actions.setOpaque(false);
        PillButton search = new PillButton("Search", Theme.ACCENT, "Find items by name");
        search.addActionListener(e -> searchTree());
        PillButton show = new PillButton("Show", Theme.SKY, "Show the chosen view");
        show.addActionListener(e -> showTreeView());
        actions.add(search);
        actions.add(show);
        g.gridy++;
        g.insets = new Insets(12, 0, 0, 0);
        right.add(actions, g);

        treeOutput = Theme.textArea(true);
        treeOutput.setText("Choose a view and press Show.");
        g.gridy++;
        g.insets = new Insets(18, 0, 0, 0);
        g.weighty = 1;
        g.fill = GridBagConstraints.BOTH;
        right.add(Theme.scroll(treeOutput), g);

        body.add(right);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private void refreshTree() {
        treeModel.setRoot(toSwing(academics.getRoot()));
        for (int i = 0; i < treeView.getRowCount(); i++) {
            treeView.expandRow(i);
        }
    }

    private static DefaultMutableTreeNode toSwing(AcademicNode node) {
        DefaultMutableTreeNode out = new DefaultMutableTreeNode(node);
        for (AcademicNode child : node.children) {
            out.add(toSwing(child));
        }
        return out;
    }

    private void refreshParentBox() {
        Object previous = parentBox.getSelectedItem();
        parentBox.removeAllItems();
        for (String key : academics.index().keySet()) {
            parentBox.addItem(key);
        }
        if (previous != null) {
            parentBox.setSelectedItem(previous);
        }
    }

    /** Clicking a node in the tree picks it as the parent for the next addition. */
    private void onTreeSelection() {
        Object node = treeView.getLastSelectedPathComponent();
        if (!(node instanceof DefaultMutableTreeNode)) {
            return;
        }
        Object user = ((DefaultMutableTreeNode) node).getUserObject();
        if (user instanceof AcademicNode) {
            parentBox.setSelectedItem(AcademicTree.pathKey(academics.pathTo((AcademicNode) user)));
        }
    }

    private void addTreeNode() {
        String key = selected(parentBox);
        AcademicNode parent = key == null ? null : academics.index().get(key);
        if (parent == null) {
            warn("Choose where the new item should go.");
            return;
        }
        String label = fNewNode.getText().trim();
        if (blank(label)) {
            warn("Enter a name for the new item.");
            return;
        }
        for (AcademicNode c : parent.children) {
            if (c.label.equalsIgnoreCase(label)) {
                warn("\"" + label + "\" is already under " + parent.label + ".");
                return;
            }
        }
        String type = "Subject";
        if ("Root".equals(parent.type)) {
            type = "Program";
        } else if ("Program".equals(parent.type)) {
            type = "Year Level";
        }
        academics.addChild(parent, label, type);
        fNewNode.setText("");
        refreshAll();
        setStatus("Added \"" + label + "\" as a " + type.toLowerCase() + ".");
    }

    private void searchTree() {
        String query = fTreeSearch.getText().trim();
        if (blank(query)) {
            warn("Type part of a name to search for.");
            return;
        }
        List<AcademicNode> hits = academics.search(query);
        if (hits.isEmpty()) {
            treeOutput.setText("Nothing matches \"" + query + "\".");
            return;
        }
        StringBuilder sb = new StringBuilder(hits.size() + " match(es):\n\n");
        for (AcademicNode n : hits) {
            sb.append("  ").append(AcademicTree.pathKey(academics.pathTo(n))).append('\n');
        }
        treeOutput.setText(sb.toString());
        treeOutput.setCaretPosition(0);
    }

    private void showTreeView() {
        String choice = selected(viewBox);
        String out;
        if ("Preorder".equals(choice)) {
            out = "Preorder: each item first, then its children from left to right\n\n"
                    + numbered(academics.preorder());
        } else if ("Postorder".equals(choice)) {
            out = "Postorder: children first, then the item itself\n\n"
                    + numbered(academics.postorder());
        } else if ("Level order".equals(choice)) {
            out = "Level order: one level at a time, top to bottom\n\n"
                    + numbered(academics.levelOrder());
        } else {
            out = academics.render();
        }
        treeOutput.setText(out);
        treeOutput.setCaretPosition(0);
    }

    private static String numbered(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            sb.append(String.format("%2d. %s%n", i + 1, items.get(i)));
        }
        return sb.toString();
    }

    private void seedAcademicTree() {
        AcademicNode root = academics.getRoot();
        AcademicNode cs = child(root, "BS Computer Science", "Program");
        AcademicNode cs1 = child(cs, "BSCS Year 1", "Year Level");
        child(cs1, "CS101 - Introduction to Programming", "Subject");
        child(cs1, "MATH101 - College Algebra", "Subject");
        AcademicNode cs2 = child(cs, "BSCS Year 2", "Year Level");
        child(cs2, "CS102 - Object-Oriented Programming", "Subject");
        child(cs2, "CS202 - Discrete Structures", "Subject");
        child(cs2, "MATH201 - Calculus I", "Subject");
        AcademicNode cs3 = child(cs, "BSCS Year 3", "Year Level");
        child(cs3, "CS201 - Data Structures and Algorithms", "Subject");
        child(cs3, "CS301 - Database Systems", "Subject");
        AcademicNode cs4 = child(cs, "BSCS Year 4", "Year Level");
        child(cs4, "CS302 - Software Engineering", "Subject");
        child(cs4, "CS401 - Capstone Project", "Subject");

        AcademicNode it = child(root, "BS Information Technology", "Program");
        AcademicNode it1 = child(it, "BSIT Year 1", "Year Level");
        child(it1, "IT101 - Computer Fundamentals", "Subject");
        child(it1, "MATH101 - College Algebra", "Subject");
        AcademicNode it2 = child(it, "BSIT Year 2", "Year Level");
        child(it2, "IT201 - Networking Fundamentals", "Subject");
    }

    private AcademicNode child(AcademicNode parent, String label, String type) {
        academics.addChild(parent, label, type);
        return parent.children.get(parent.children.size() - 1);
    }

    /* --------------------------------- search --------------------------------- */

    private JPanel buildSearch() {
        JPanel page = pageShell("Search");
        JPanel body = new JPanel(new GridLayout(1, 2, 20, 0));
        body.setOpaque(false);

        RoundedPanel left = new RoundedPanel(new GridBagLayout());
        GridBagConstraints g = newFormConstraints();
        left.add(Theme.heading("Find a student"), g);

        fSearchId = Theme.field(16, "e.g. 2026-0001");
        fSearchId.addActionListener(e -> searchStudent());
        formRow(left, g, "Student ID", fSearchId);

        PillButton search = new PillButton("Search", Theme.ACCENT, "Look up a student by ID");
        search.addActionListener(e -> searchStudent());
        g.gridy++;
        g.insets = new Insets(12, 0, 0, 0);
        left.add(search, g);

        searchResult = Theme.textArea(false);
        searchResult.setText("Type a Student ID and press Search.");
        g.gridy++;
        g.insets = new Insets(18, 0, 0, 0);
        g.weighty = 1;
        g.fill = GridBagConstraints.BOTH;
        left.add(Theme.scroll(searchResult), g);
        body.add(left);

        RoundedPanel right = new RoundedPanel(new BorderLayout(0, 14));
        right.add(Theme.heading("Storage slots"), BorderLayout.NORTH);

        slotGrid = new JPanel(new GridLayout(0, 3, 12, 12));
        slotGrid.setOpaque(false);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(Theme.SURFACE);
        wrapper.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        wrapper.add(slotGrid, BorderLayout.NORTH);
        right.add(Theme.scroll(wrapper), BorderLayout.CENTER);

        slotStatsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        slotStatsRow.setOpaque(false);
        right.add(slotStatsRow, BorderLayout.SOUTH);
        body.add(right);

        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private void searchStudent() {
        String id = fSearchId.getText().trim();
        if (blank(id)) {
            warn("Enter a Student ID to search.");
            return;
        }
        int slot = students.indexOf(id);
        Student s = students.get(id);

        StringBuilder sb = new StringBuilder();
        if (s == null) {
            sb.append("No student has this ID.");
        } else {
            sb.append("Name:       ").append(s.fullName()).append('\n');
            sb.append("Program:    ").append(s.program).append('\n');
            sb.append("Year level: ").append(s.yearLevel).append('\n');
            sb.append("Completed:  ").append(blank(s.completedText()) ? "none" : s.completedText());
        }
        searchResult.setText(sb.toString());
        searchResult.setCaretPosition(0);
        refreshSlotView(s == null ? -1 : slot);
    }

    private void refreshSlotView(int highlight) {
        slotGrid.removeAll();
        for (int i = 0; i < students.capacity(); i++) {
            List<String> keys = students.keysInSlot(i);
            slotGrid.add(new SlotTile(i, keys, keys.size() > 1, i == highlight));
        }
        slotGrid.revalidate();
        slotGrid.repaint();

        slotStatsRow.removeAll();
        slotStatsRow.add(new Chip("Records " + students.size(), Theme.ACCENT_SOFT, Theme.ACCENT, true));
        slotStatsRow.add(new Chip("Slots " + students.capacity(), Theme.SKY_SOFT, Theme.SKY_TEXT, true));
        slotStatsRow.add(new Chip("Load " + String.format("%.2f", students.loadFactor()),
                Theme.GREEN_SOFT, Theme.GREEN_TEXT, true));
        slotStatsRow.add(new Chip("Shared " + students.collisionCount(),
                Theme.AMBER_SOFT, Theme.AMBER_TEXT, true));
        slotStatsRow.revalidate();
        slotStatsRow.repaint();
    }

    /* ------------------------------ prerequisites ------------------------------ */

    private JPanel buildPrerequisites() {
        JPanel page = pageShell("Prerequisites");
        JPanel body = new JPanel(new GridLayout(1, 2, 20, 0));
        body.setOpaque(false);

        RoundedPanel left = new RoundedPanel(new GridBagLayout());
        GridBagConstraints g = newFormConstraints();
        left.add(Theme.heading("New subject"), g);

        fCode = Theme.field(16, "e.g. CS450");
        fTitle = Theme.field(16, "Subject title");
        fUnits = Theme.field(16, "e.g. 3");
        fUnits.addActionListener(e -> addSubject());
        formRow(left, g, "Code", fCode);
        formRow(left, g, "Title", fTitle);
        formRow(left, g, "Units", fUnits);

        PillButton addSubject = new PillButton("Add subject", Theme.GREEN, "Add a new subject");
        addSubject.addActionListener(e -> addSubject());
        g.gridy++;
        g.insets = new Insets(12, 0, 0, 0);
        left.add(addSubject, g);

        g.gridy++;
        g.insets = new Insets(24, 0, 0, 0);
        left.add(Theme.heading("Links and routes"), g);

        cbA = new JComboBox<>();
        cbB = new JComboBox<>();
        subjectBoxes.add(cbA);
        subjectBoxes.add(cbB);
        formRow(left, g, "Subject A", cbA);
        formRow(left, g, "Subject B", cbB);

        fEligibilityId = Theme.field(16, "e.g. 2026-0001");
        fEligibilityId.addActionListener(e -> checkEligibility());
        formRow(left, g, "Student ID", fEligibilityId);

        PillButton link = new PillButton("Link A -> B", Theme.ACCENT, "A becomes a prerequisite of B");
        link.addActionListener(e -> addPrerequisite());
        PillButton all = new PillButton("Show all links", Theme.MUTED, "Show every subject and its links");
        all.addActionListener(e -> showGraphOverview());
        PillButton unlocked = new PillButton("Unlocked by A", Theme.SKY, "Everything A leads to, level by level");
        unlocked.addActionListener(e -> runBfs());
        PillButton deep = new PillButton("Explore A deeply", Theme.SKY, "Everything A leads to, following each chain");
        deep.addActionListener(e -> runDfs());
        PillButton route = new PillButton("Route A to B", Theme.SKY, "Shortest chain of prerequisites from A to B");
        route.addActionListener(e -> runPath());
        PillButton needed = new PillButton("Needed for B", Theme.SKY, "Every subject that must come before B");
        needed.addActionListener(e -> runAllPrerequisites());
        PillButton order = new PillButton("Course order", Theme.SKY, "A safe order to take every subject");
        order.addActionListener(e -> runTopological());
        PillButton eligible = new PillButton("Check eligibility", Theme.AMBER, "Can this student take B yet?");
        eligible.addActionListener(e -> checkEligibility());

        JPanel grid = new JPanel(new GridLayout(0, 2, 8, 8));
        grid.setOpaque(false);
        grid.add(link);
        grid.add(all);
        grid.add(unlocked);
        grid.add(deep);
        grid.add(route);
        grid.add(needed);
        grid.add(order);
        grid.add(eligible);
        g.gridy++;
        g.insets = new Insets(12, 0, 0, 0);
        left.add(grid, g);

        JPanel filler = new JPanel();
        filler.setOpaque(false);
        g.gridy++;
        g.weighty = 1;
        left.add(filler, g);
        body.add(plainScroll(left));

        RoundedPanel right = new RoundedPanel(new BorderLayout(0, 12));
        right.add(Theme.heading("Results"), BorderLayout.NORTH);

        courseList = new JPanel(new GridBagLayout());
        courseList.setBackground(Theme.SURFACE);
        courseList.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        graphOutput = Theme.textArea(false);

        resultsCards = new CardLayout();
        resultsHost = new JPanel(resultsCards);
        resultsHost.setOpaque(false);
        resultsHost.add(Theme.scroll(courseList), "cards");
        resultsHost.add(Theme.scroll(graphOutput), "text");
        right.add(resultsHost, BorderLayout.CENTER);
        body.add(right);

        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private void addSubject() {
        String code = fCode.getText().trim().toUpperCase();
        String title = fTitle.getText().trim();
        if (blank(code)) {
            warn("Enter a subject code, for example CS450.");
            return;
        }
        if (!code.matches("[A-Z0-9-]+")) {
            warn("Subject codes can only contain letters, numbers and dashes.");
            return;
        }
        if (blank(title)) {
            warn("Enter a subject title.");
            return;
        }
        int units;
        try {
            units = Integer.parseInt(fUnits.getText().trim());
        } catch (NumberFormatException ex) {
            warn("Units must be a whole number, for example 3.");
            return;
        }
        if (units < 1 || units > 12) {
            warn("Units must be between 1 and 12.");
            return;
        }
        if (!courses.addSubject(code, title, units)) {
            warn("Subject " + code + " already exists.");
            return;
        }
        fCode.setText("");
        fTitle.setText("");
        fUnits.setText("");
        refreshAll();
        showCourseCards();
        setStatus("Added " + code + " - " + title + ".");
    }

    private void addPrerequisite() {
        String a = selected(cbA);
        String b = selected(cbB);
        if (a == null || b == null) {
            warn("Add at least two subjects first.");
            return;
        }
        try {
            courses.addPrerequisite(a, b);
        } catch (IllegalArgumentException ex) {
            warn(ex.getMessage());
            return;
        }
        refreshAll();
        showCourseCards();
        setStatus("Linked " + a + " to " + b + ".");
    }

    private void showGraphOverview() {
        showCourseCards();
    }

    private void runBfs() {
        String a = selected(cbA);
        if (a == null) {
            return;
        }
        showGraphText("Everything " + a + " leads to, level by level\n\n"
                + String.join("  ->  ", courses.bfs(a)));
    }

    private void runDfs() {
        String a = selected(cbA);
        if (a == null) {
            return;
        }
        showGraphText("Everything " + a + " leads to, following each chain\n\n"
                + String.join("  ->  ", courses.dfs(a)));
    }

    private void runPath() {
        String a = selected(cbA);
        String b = selected(cbB);
        if (a == null || b == null) {
            return;
        }
        List<String> path = courses.findPath(a, b);
        if (path.isEmpty()) {
            showGraphText("There is no prerequisite chain from " + a + " to " + b + ".");
        } else {
            showGraphText("Shortest chain from " + a + " to " + b + "\n\n"
                    + String.join("  ->  ", path) + "\n\nSteps: " + (path.size() - 1));
        }
    }

    private void runAllPrerequisites() {
        String b = selected(cbB);
        if (b == null) {
            return;
        }
        Set<String> all = courses.allPrerequisites(b);
        showGraphText(all.isEmpty()
                ? b + " has no prerequisites."
                : "Everything that must come before " + b + ":\n\n" + String.join(", ", all));
    }

    private void runTopological() {
        showGraphText("A safe order to take every subject\n\n"
                + String.join("  ->  ", courses.topologicalOrder()));
    }

    private void checkEligibility() {
        String b = selected(cbB);
        if (b == null) {
            warn("Choose a subject in Subject B.");
            return;
        }
        String id = fEligibilityId.getText().trim();
        if (blank(id)) {
            warn("Enter a Student ID.");
            return;
        }
        Student s = students.get(id);
        if (s == null) {
            warn("No student has this ID.");
            return;
        }
        if (s.completed.contains(b)) {
            showGraphText(s.fullName() + " has already completed " + b + ".");
            return;
        }
        List<String> missing = courses.missingPrerequisites(b, s.completed);
        showGraphText(missing.isEmpty()
                ? s.fullName() + " can take " + b + " now."
                : s.fullName() + " still needs " + String.join(", ", missing) + " before " + b + ".");
    }

    private void showGraphText(String text) {
        graphOutput.setText(text);
        graphOutput.setCaretPosition(0);
        resultsCards.show(resultsHost, "text");
    }

    private void showCourseCards() {
        resultsCards.show(resultsHost, "cards");
    }

    private void refreshCourseCards() {
        courseList.removeAll();
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        g.insets = new Insets(0, 0, 12, 0);
        int row = 0;
        for (String code : courses.codes()) {
            g.gridy = row++;
            courseList.add(new CourseCard(courses.subject(code),
                    courses.directPrerequisites(code), courses.directUnlocks(code)), g);
        }
        g.gridy = row;
        g.weighty = 1;
        g.insets = new Insets(0, 0, 0, 0);
        JPanel filler = new JPanel();
        filler.setOpaque(false);
        courseList.add(filler, g);
        courseList.revalidate();
        courseList.repaint();
    }

    private void refreshSubjectCombos() {
        for (JComboBox<String> box : subjectBoxes) {
            Object previous = box.getSelectedItem();
            box.removeAllItems();
            for (String code : courses.codes()) {
                box.addItem(code);
            }
            if (previous != null) {
                box.setSelectedItem(previous);
            }
        }
    }

    private void seedCurriculum() {
        courses.addSubject("MATH101", "College Algebra", 3);
        courses.addSubject("CS101", "Introduction to Programming", 3);
        courses.addSubject("CS102", "Object-Oriented Programming", 3);
        courses.addSubject("CS201", "Data Structures and Algorithms", 3);
        courses.addSubject("CS202", "Discrete Structures", 3);
        courses.addSubject("MATH201", "Calculus I", 3);
        courses.addSubject("CS301", "Database Systems", 3);
        courses.addSubject("CS302", "Software Engineering", 3);
        courses.addSubject("CS401", "Capstone Project", 3);
        courses.addSubject("IT101", "Computer Fundamentals", 3);
        courses.addSubject("IT201", "Networking Fundamentals", 3);

        courses.addPrerequisite("CS101", "CS102");
        courses.addPrerequisite("CS102", "CS201");
        courses.addPrerequisite("MATH101", "CS202");
        courses.addPrerequisite("MATH101", "MATH201");
        courses.addPrerequisite("CS201", "CS301");
        courses.addPrerequisite("CS201", "CS302");
        courses.addPrerequisite("CS102", "CS302");
        courses.addPrerequisite("CS301", "CS401");
        courses.addPrerequisite("CS302", "CS401");
        courses.addPrerequisite("IT101", "IT201");
    }

    /* --------------------------------- shared --------------------------------- */

    private static GridBagConstraints newFormConstraints() {
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.gridy = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        return g;
    }

    /** Adds a label and an input as two stacked rows of a GridBag form. */
    private static void formRow(JPanel card, GridBagConstraints g, String label, JComponent input) {
        g.gridy++;
        g.insets = new Insets(12, 0, 4, 0);
        card.add(Theme.muted(label), g);
        g.gridy++;
        g.insets = new Insets(0, 0, 0, 0);
        Theme.style(input);
        card.add(input, g);
    }

    private static String selected(JComboBox<String> box) {
        return (String) box.getSelectedItem();
    }

    private static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** Re-renders every page from the current data. Call after any change. */
    private void refreshAll() {
        refreshPrograms();
        refreshStudents();
        refreshTree();
        refreshParentBox();
        refreshSubjectCombos();
        refreshSlotView(-1);
        refreshCourseCards();
        refreshDashboard();
    }

    private void setStatus(String text) {
        statusLabel.setText(text);
    }

    private void warn(String message) {
        JOptionPane.showMessageDialog(this, message, "EduTrack", JOptionPane.WARNING_MESSAGE);
    }
}