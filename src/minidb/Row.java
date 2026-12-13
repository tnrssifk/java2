package minidb;

import java.util.ArrayList;
import java.util.List;

public class Row implements java.io.Serializable {
    private static final long serialVersionUID = 1L;

    private List<Object> values;

    public Row() {
        this.values = new ArrayList<>();
    }

    public Row(List<Object> values) {
        this.values = new ArrayList<>(values);
    }

    public Object getValue(int index) {
        return values.get(index);
    }

    public void setValue(int index, Object value) {
        values.set(index, value);
    }

    public int size() {
        return values.size();
    }

    @Override
    public String toString() {
        return values.toString();
    }
}