package org.example;
import java.util.Objects;

/** Открытая адресация - все элементы хранятся в самом массиве. Правило пробирования - p = (hash(key) + i) & mask;
 * Ходим по ячейкам с переходом в начало(зацикливаясь) пока не нашли свободную или удалённую (DELETED) ячейку;
 * Смотрим hash(key) & mask == 7, занято, смотрим 8 - свободно -> вставили элемент.
 * Если два разных ключа попали в одну ячейку массива, то просто ищем дальше где свободно. */
public class MyHashSet<E> {

    private static final int DEFAULT_CAPACITY = 262_144; // начальный размер таблицы (степень двойки)
    private static final float LOAD_FACTOR = 0.75f; // критическая заполненность (когда делать resize)

    private Object[] table; // тут храним элементы множества
    private int size; // количество живых элементов
    private int threshold; // порог для resize
    private int numDeleted = 0; // количество удаленных слотов
    private static final Object DELETED = new Object(); // маркируем удаленный элемент - этот маркер нужен чтобы вставка и поиск продолжали работать корректно после удаления

    public MyHashSet() {
        table = new Object[DEFAULT_CAPACITY];
        threshold = (int)(DEFAULT_CAPACITY * LOAD_FACTOR);
    }

    public int size() {
        return size;
    }

    private int hash(Object key) {
        int h = (key == null) ? 0 : key.hashCode();
        return h ^ (h >>> 16); // перемешиваем биты
    }

    public boolean add(E key) {
        if (size >= threshold) resize();
        int len = table.length, // длина таблицы
                mask = len - 1, // маска (таблица всегда степень двойки)
                idx = hash(key) & mask, // начальный индекс по hash
                del = -1; // индекс первого DELETED слота если встретится
        for (int i = 0; i < len; ++i) { // идем по линии
            int p = (idx + i) & mask; // к следующей ячейке (шаг = 1), по кругу (через & mask).
            Object s = table[p];
            if (s == null) { // когда свободное место найдено
                table[(del != -1) ? del : p] = key; // если ранее встретили DELETED, то берем его
                size++;
                return true; // добавляем
            }
            if (s == DELETED && del == -1) del = p; // первый DELETED сохраняем будет нужен для вставки
            else if (Objects.equals(s, key)) return false; // если уже есть такой элемент, не вставляем
        }
        throw new IllegalStateException("Set is full"); // если попадем в ;; но это маловероятно
    }

    public boolean remove(Object key) {
        int len = table.length, mask = len - 1, idx = hash(key) & mask;
        for (int i = 0; i < len; ++i) {
            int p = (idx + i) & mask;
            Object s = table[p];
            if (s == null) return false; // ищем до пустой ячейки
            if (s != DELETED && Objects.equals(s, key)) { // находим совпадение
                table[p] = DELETED; // помечаем как DELETED
                size--;
                numDeleted++;
                if (numDeleted > table.length / 2) resize(); // если DELETED > 50% таблицы, то чистимся
                return true;
            }
        }
        return false;
    }

    private void resize() {
        Object[] oldTable = table;
        int newLen = oldTable.length * 2;
        int mask = newLen - 1;
        Object[] newTable = new Object[newLen];
        int newSize = 0;
        for (int i = 0; i < oldTable.length; ++i) {
            Object o = oldTable[i];
            if (o != null && o != DELETED) { // копируем только живых
                int h = hash(o);
                for (int j = 0; j <= mask; ++j) { // опять пробируем в новой таблице
                    int p = (h + j) & mask;
                    if (newTable[p] == null) {
                        newTable[p] = o;
                        newSize++;
                        break;
                    }
                }
            }
        }
        table = newTable; // переключаемся на новый массив
        size = newSize;
        threshold = (int) (newLen * LOAD_FACTOR);
        numDeleted = 0; // обнуляем счётчик и таким образом, таблица чистая от DELETED
    }

    public static void main(String[] args) {
        final int LOOPS = 50;
        final int ELEMENTS = 10_000;
        final int REPORT_EVERY = 5;

        MyHashSet<String> stringSet = new MyHashSet<>();
        MyHashSet<Integer> intSet = new MyHashSet<>();

        class MyData {
            int a, b;
            MyData(int a, int b) { this.a = a; this.b = b; }
            @Override
            public boolean equals(Object o) {
                if (this == o) return true;
                if (o == null || getClass() != o.getClass()) return false;
                MyData d = (MyData) o;
                return a == d.a && b == d.b;
            }
            @Override
            public int hashCode() { return a * 31 + b; }
        }
        MyHashSet<MyData> dataSet = new MyHashSet<>();

        long start = System.nanoTime();

        // строки
        for (int l = 0; l < LOOPS; ++l) {
            for (int i = 0; i < ELEMENTS; ++i) stringSet.add("item_L" + l + "_" + i);
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[String] Loop " + (l + 1) + ": size = " + stringSet.size());
            for (int i = 0; i < ELEMENTS; ++i) stringSet.remove("item_L" + l + "_" + i);
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[String] Loop " + (l + 1) + ": size = " + stringSet.size());
        }

        // инты
        for (int l = 0; l < LOOPS; ++l) {
            for (int i = 0; i < ELEMENTS; ++i) intSet.add(l * ELEMENTS + i);
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[Int] Loop " + (l + 1) + ": size = " + intSet.size());
            for (int i = 0; i < ELEMENTS; ++i) intSet.remove(l * ELEMENTS + i);
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[Int] Loop " + (l + 1) + ": size = " + intSet.size());
        }

        // объекты (очень долго из за аллокаций и GC...)
        for (int l = 0; l < LOOPS; ++l) {
            for (int i = 0; i < ELEMENTS; ++i) dataSet.add(new MyData(l, i));
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[Obj] Loop " + (l + 1) + ": size = " + dataSet.size());
            for (int i = 0; i < ELEMENTS; ++i) dataSet.remove(new MyData(l, i));
            if ((l + 1) % REPORT_EVERY == 0) System.out.println("[Obj] Loop " + (l + 1) + ": size = " + dataSet.size());
        }

        long end = System.nanoTime();
        double seconds = (end - start) / 1_000_000_000.0;

        System.out.printf("Тест на строки, int, объекты: %d циклов по %d элементов (%.1f млн вставок+удалений)\n",
                LOOPS, ELEMENTS, 6.0 * LOOPS * ELEMENTS / 1e6);
        System.out.printf("Общее время: %.3f сек\n", seconds);
        System.out.println("[String] Итоговый размер: " + stringSet.size());
        System.out.println("[Int] Итоговый размер: " + intSet.size());
        System.out.println("[Obj] Итоговый размер: " + dataSet.size());
    }
}