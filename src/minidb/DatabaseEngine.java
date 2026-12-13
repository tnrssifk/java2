package minidb;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Ядро СУБД. Управляет таблицами, данными и индексами.
 * Реализует паттерн Repository.
 */
public class DatabaseEngine implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    private Map<String, TableSchema> schemas = new HashMap<>();
    private Map<String, List<Row>> tables = new HashMap<>();

    private Map<String, Map<String, Map<Object, Set<Integer>>>> indexes = new HashMap<>();

    private static final String DATA_DIR = "db_data";


    public DatabaseEngine() {
        loadData();
    }

    public void createTable(TableSchema schema) {
        if (schemas.containsKey(schema.getName())) {
            throw new IllegalArgumentException("Таблица '" + schema.getName() + "' уже существует");
        }
        schemas.put(schema.getName(), schema);
        tables.put(schema.getName(), new ArrayList<>());
        indexes.put(schema.getName(), new HashMap<>());
        saveData();
    }

    public void insert(String tableName, Row row) {
        TableSchema schema = schemas.get(tableName);
        if (schema == null) throw new IllegalArgumentException("Таблица не найдена: " + tableName);


        Object pkVal = row.getValue(schema.getPrimaryKeyIndex());
        List<Row> rows = tables.get(tableName);
        for (Row r : rows) {
            if (Objects.equals(r.getValue(schema.getPrimaryKeyIndex()), pkVal)) {
                throw new IllegalArgumentException("Нарушение уникальности PK: " + pkVal);
            }
        }

        rows.add(row);
        updateIndexesOnInsert(tableName, row, rows.size() - 1);
        saveData();
    }

    public List<Row> select(String tableName, String whereCol, Object whereVal) {
        List<Row> rows = tables.get(tableName);
        if (whereCol == null) return new ArrayList<>(rows);


        Map<String, Map<Object, Set<Integer>>> tableIdx = indexes.get(tableName);
        if (tableIdx != null && tableIdx.containsKey(whereCol)) {
            Set<Integer> idxSet = tableIdx.get(whereCol).get(whereVal);
            if (idxSet != null) {
                return idxSet.stream().map(rows::get).collect(Collectors.toList());
            }
        }


        return rows.stream()
                .filter(r -> Objects.equals(r.getValue(schemas.get(tableName).getColumnIndex(whereCol)), whereVal))
                .collect(Collectors.toList());
    }

    public int update(String tableName, String setCol, Object newVal, String whereCol, Object whereVal) {
        List<Row> rows = tables.get(tableName);
        TableSchema schema = schemas.get(tableName);
        int count = 0;
        for (Row r : rows) {
            if (Objects.equals(r.getValue(schema.getColumnIndex(whereCol)), whereVal)) {
                removeFromIndex(tableName, setCol, r.getValue(schema.getColumnIndex(setCol)), rows.indexOf(r));
                r.setValue(schema.getColumnIndex(setCol), newVal);
                addToIndex(tableName, setCol, newVal, rows.indexOf(r));
                count++;
            }
        }
        if (count > 0) saveData();
        return count;
    }

    public int delete(String tableName, String whereCol, Object whereVal) {
        List<Row> rows = tables.get(tableName);
        TableSchema schema = schemas.get(tableName);
        Iterator<Row> it = rows.iterator();
        int count = 0;
        while (it.hasNext()) {
            Row r = it.next();
            if (Objects.equals(r.getValue(schema.getColumnIndex(whereCol)), whereVal)) {
                removeFromAllIndexes(tableName, r, rows.indexOf(r));
                it.remove();
                count++;
            }
        }
        if (count > 0) saveData();
        return count;
    }

    public void createIndex(String tableName, String columnName) {
        TableSchema schema = schemas.get(tableName);
        List<Row> rows = tables.get(tableName);
        Map<Object, Set<Integer>> colIndex = new HashMap<>();

        for (int i = 0; i < rows.size(); i++) {
            Object val = rows.get(i).getValue(schema.getColumnIndex(columnName));
            colIndex.computeIfAbsent(val, v -> new HashSet<>()).add(i);
        }

        indexes.computeIfAbsent(tableName, t -> new HashMap<>()).put(columnName, colIndex);
        saveData();
    }


    private void updateIndexesOnInsert(String table, Row row, int idx) {
        Map<String, Map<Object, Set<Integer>>> tIdx = indexes.get(table);
        if (tIdx == null) return;
        TableSchema s = schemas.get(table);
        for (String col : tIdx.keySet()) {
            Object val = row.getValue(s.getColumnIndex(col));
            tIdx.get(col).computeIfAbsent(val, v -> new HashSet<>()).add(idx);
        }
    }

    private void addToIndex(String table, String col, Object val, int idx) {
        Map<Object, Set<Integer>> cIdx = indexes.get(table).get(col);
        if (cIdx != null) cIdx.computeIfAbsent(val, v -> new HashSet<>()).add(idx);
    }

    private void removeFromIndex(String table, String col, Object oldVal, int idx) {
        Map<Object, Set<Integer>> cIdx = indexes.get(table).get(col);
        if (cIdx != null) {
            Set<Integer> set = cIdx.get(oldVal);
            if (set != null) {
                set.remove(idx);
                if (set.isEmpty()) cIdx.remove(oldVal);
            }
        }
    }

    private void removeFromAllIndexes(String table, Row row, int idx) {
        Map<String, Map<Object, Set<Integer>>> tIdx = indexes.get(table);
        if (tIdx == null) return;
        TableSchema s = schemas.get(table);
        for (String col : tIdx.keySet()) {
            removeFromIndex(table, col, row.getValue(s.getColumnIndex(col)), idx);
        }
    }

    // Сохранение и загрузка

    private void saveData() {
        try {
            Files.createDirectories(Paths.get(DATA_DIR));


            try (ObjectOutputStream oos = new ObjectOutputStream(
                    new FileOutputStream(DATA_DIR + "/schemas.dat"))) {
                oos.writeObject(schemas);
            }

            // Сохраняем таблицы
            try (ObjectOutputStream oos = new ObjectOutputStream(
                    new FileOutputStream(DATA_DIR + "/tables.dat"))) {
                oos.writeObject(tables);
            }

            // Сохраняем индексы
            try (ObjectOutputStream oos = new ObjectOutputStream(
                    new FileOutputStream(DATA_DIR + "/indexes.dat"))) {
                oos.writeObject(indexes);
            }
        } catch (IOException e) {
            System.err.println("Ошибка сохранения: " + e.getMessage());
        }
    }


    @SuppressWarnings("unchecked")
    private void loadData() {
        try {
            java.nio.file.Path dir = Paths.get(DATA_DIR);
            if (Files.exists(dir.resolve("schemas.dat"))) {
                // Загрузка схем
                try (ObjectInputStream ois = new ObjectInputStream(
                        new FileInputStream(dir.resolve("schemas.dat").toFile()))) {
                    schemas = (Map<String, TableSchema>) ois.readObject();
                }

                // Загрузка таблиц
                try (ObjectInputStream ois = new ObjectInputStream(
                        new FileInputStream(dir.resolve("tables.dat").toFile()))) {
                    tables = (Map<String, List<Row>>) ois.readObject();
                }

                // Загрузка индексов
                try (ObjectInputStream ois = new ObjectInputStream(
                        new FileInputStream(dir.resolve("indexes.dat").toFile()))) {
                    indexes = (Map<String, Map<String, Map<Object, Set<Integer>>>>) ois.readObject();
                }
            }
        } catch (Exception e) {
            System.out.println("База пуста или повреждена. Начинаем с чистого листа.");
            if (schemas == null) schemas = new HashMap<>();
            if (tables == null) tables = new HashMap<>();
            if (indexes == null) indexes = new HashMap<>();
        }
    }

    public TableSchema getSchema(String name) {
        return schemas.get(name);
    }

    public List<Row> getAllRows(String name) {
        return tables.getOrDefault(name, new ArrayList<>());
    }
}