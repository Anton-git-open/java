/*
    Суть концепции:

    DirtyList<T> - гибридный список на массиве и двусвязном списке с поддержкой "дыр" (free slots).
    Каждый элемент списка хранится в массиве nodes, а также связан с соседями через поля next/prev * (двусвязный список).

    Введены понятия:

        Физический индекс - индекс в массиве nodes. Сюда можно быстро положить/удалить элемент,
            а дырявые (free) позиции можно переиспользовать без перемещения остальных элементов.

        Логический индекс - индекс в "живой" последовательности элементов (от 0 до size-1), как если бы элементы лежали вплотную.
            Логический индекс соответствует месту элемента при обходе от head через next до tail.

    Такой подход позволяет:

        1. Быстро вставлять элементы в конец или на место удалённых ("дыр") - O(1).
        2. Быстро удалять элементы по физическому индексу (remove) - O(1) на элемент.
        3. Вставлять и удалять по логическому индексу - O(n), но после compact логика как у обычного списка - O(1).
        4. Автокомпактировать(либо адаптивный вызов - compact/trimToSize) структуру, при ее сильной "разряженности" устраняя дырки и минимизируя память.

    Практическая польза:
        Такой "DirtyList" полезен для сценариев, где:

        1. Вам часто приходится массово удалять элементы по индексам.
        2. Часто добавляются новые элементы после массовых удалений.
        3. Хотите избежать затрат на сдвиги элементов (как в ArrayList) при частых удалениях.
        4. Нужна возможность быстро освободить память (compact/trimToSize).
*/

package org.example;

import java.util.Collection;
import java.util.Objects;

public class DirtyList<T> {
    public static class Node<T> {
        T data;
        Node<T> next, prev;
        int index;
        Node(T data, int index) { this.data = data; this.index = index; }
    }

    private Node<T>[] nodes;
    private int[] freeSlots;
    private int capacity, size, freeCount;
    private Node<T> head, tail;
    private int dirtyCount = 0, accessCount = 0;
    private static final int ADAPTIVE_FACTOR = 3;

    @SuppressWarnings("unchecked")
    public DirtyList() {
        capacity = 16;
        nodes = (Node<T>[]) new Node[capacity];
        freeSlots = new int[capacity];
        head = tail = null; size = freeCount = 0;
    }

    /*
      Метод (1)увеличивает ёмкость внутреннего массива, если элементов (size) и дыр (freeCount) стало слишком много для текущей capacity.
      Этот метод гарантирует, что всегда будет достаточно места для добавления новых элементов
      и для хранения информации о свободных слотах ("дырках").
      Обычно вызывается перед вставкой новых элементов.
     */
    private void ensureCapacity() {
        if (size + freeCount >= capacity) { // 1

            int newCapacity = capacity + (capacity >> 1);
            Node<T>[] newNodes = (Node<T>[]) new Node[newCapacity];
            System.arraycopy(nodes, 0, newNodes, 0, capacity);
            nodes = newNodes;

            int[] newFree = new int[newCapacity];
            System.arraycopy(freeSlots, 0, newFree, 0, freeCount);
            freeSlots = newFree;
            capacity = newCapacity;
        }
    }

    /*
      Выделяет индекс для размещения нового элемента:
        - (1)Если есть "дыры" (freeSlots), возвращает свободный индекс (O(1)).
        - (2)Если дыр нет, ищет первое свободное место в массиве nodes (O(n)), обычно вызывается редко.
        - (3)Если нет свободных мест - бросает исключение (вызовите ensureCapacity() заранее!).
     */
    private int allocateIndex() {
        if (freeCount > 0) {
            if (dirtyCount > 0) dirtyCount--;
            if (freeCount > capacity)
                throw new IllegalStateException("freeCount overflow! Internal structure corrupted.");
            int idx = freeSlots[--freeCount]; // 1
            if (idx < 0 || idx >= capacity)
                throw new IllegalStateException("Corrupted freeSlots contents: " + idx);
            return idx;
        }
        for (int i = 0; i < capacity; i++) if (nodes[i] == null) return i; // 2
        throw new IllegalStateException("No free slots available! Call ensureCapacity() before insert."); // 3
    }

    // --- Универсальный add ---
    public void add(T data) { add(data, size); }

    /**
     * Универсальная вставка элемента data на позицию logicalIndex.
     * Позволяет добавить в голову, хвост, в середину (как обычный List).
     * Быстрая вставка в хвост или в "дырку" O(1), в середину O(n).
     * @param data         добавляемое значение (может быть null)
     * @param logicalIndex индекс для вставки (0..size)
     * @throws IndexOutOfBoundsException если индекс вне диапазона
     */
    public void add(T data, int logicalIndex) {
        if (logicalIndex < 0 || logicalIndex > size)
            throw new IndexOutOfBoundsException("Index: " + logicalIndex + ", Size: " + size);

        ensureCapacity();
        int idx = (freeCount == 0 && size < capacity) ? size : allocateIndex();
        Node<T> node = new Node<>(data, idx);

        if (size == 0) {
            head = tail = node;
        } else if (logicalIndex == 0) { // в начало
            node.next = head;
            head.prev = node;
            head = node;
        } else if (logicalIndex == size) { // в конец
            node.prev = tail;
            tail.next = node;
            tail = node;
        } else { // в середину
            Node<T> next = getNodeByLogicalIndex(logicalIndex);
            Node<T> prev = next.prev;
            node.prev = prev;
            node.next = next;
            if (prev != null) prev.next = node;
            next.prev = node;
        }
        nodes[idx] = node;
        size++;
    }

    /**
     * Добавляет все элементы из указанной коллекции (Iterable) в конец списка.
     * Можно передавать любую коллекцию, массив, результат генерации и т.д.
     * Использует универсальный add(item), т.е. элементы добавляются в хвост с возможным использованием дыр (free slots).
     * @param collection Iterable<T> - коллекция, элементы которой будут добавлены (не может быть null)
     * @throws NullPointerException если collection == null
     */
    public void addAll(Iterable<T> collection) {
        Objects.requireNonNull(collection, "Collection to addAll must not be null");
        if (collection instanceof Collection<?>) {
            int newElems = ((Collection<?>) collection).size();
            if (newElems > 0) {
                while (size + freeCount + newElems > capacity) {
                    ensureCapacity();
                }
            }
        }
        for (T item : collection) add(item);
    }

    /**
     * Удаляет элемент по логическому индексу (O(n)).
     * Логический индекс - это позиция в "живом" списке (0...size-1), игнорируя дырки.
     * После удаления структура остаётся согласованной, а индекс становится свободным (дырой).
     *
     * @param logicalIndex логический индекс (позиция элемента в последовательности)
     * @return значение удалённого элемента
     * @throws IndexOutOfBoundsException если индекс вне диапазона
     */
    public T remove(int logicalIndex) {
        if (logicalIndex < 0 || logicalIndex >= size) // проверка границ
            throw new IndexOutOfBoundsException("Index: " + logicalIndex + ", Size: " + size);
        accessCount++; // считаем обращения
        triggerCompact(); // возможно, если большая "разряженность" делаем авто-компакт
        Node<T> node = getNodeByLogicalIndex(logicalIndex); // находим узел
        if (node == null) throw new IndexOutOfBoundsException("Index: " + logicalIndex + ", Size: " + size);
        T data = node.data; // сохраняем адрес возврата
        removeNode(node); // удаляем узел из структуры
        return data; // возвращаем что удалили
    }

    /**
     * Удаляет первое вхождение элемента по значению (O(n)).
     * Если найден - удаляет и возвращает true. Если не найден - false.
     * При высокой "грязности" (много дыр) - выполняет компакт/оптимизацию перед поиском.
     */
    public boolean remove(Object value) {
        // При большом числе дыр - авто-компакт для ускорения поиска по значению!
        if (dirtyCount > 0 && dirtyRatio() > 0.5) { // если грязи больше 50%, то делаем:
            compact(); // сжимаем и убираем дыры
            if (capacity > size * 5) trimToSize(); // если массив сильно увеличился, освобождаем память
            dirtyCount = 0;
            accessCount = 0;
        }
        Node<T> node = head; // поиск по линии
        while (node != null) {
            if (Objects.equals(node.data, value)) return removeNode(node);
            node = node.next;
        }
        return false;
    }

    /** Удаляет элемент по ссылке на Node (O(1) если Node валидна и жива). */
    public boolean remove(Node<T> node) {
        return removeNode(node);
    }

    /** Быстрое массовое удаление по физическим индексам (дырки),
     * позволяет удалять много элементов за O(k),
     * где k - число удаляемых элементов.
     */
    public void remove(int[] indices) {
        if (indices == null) return;
        for (int idx : indices) {
            if (idx < 0 || idx >= capacity) continue; // игнорируем индексы вне диапазона массива nodes
            Node<T> node = getNodeByPhysicalIndex(idx); // проверяем, что индекс валиден (от 0 до capacity-1) и получаем узел
            if (node != null) removeNode(node); // если не null, значит позиция занята и можно удалять
        }
    }

    /** Удаляет первый (head) элемент списка и возвращает его значение. */
    public T removeFirst() {
        if (head == null) throw new java.util.NoSuchElementException();
        T data = head.data; // сохраняем адрес возврата
        removeNode(head); // удаляем с валидным обновлением связей
        return data; // возвращаем что удалили
    }

    /** Удаляет последний (tail) элемент списка и возвращает его значение. */
    public T removeLast() {
        if (tail == null) throw new java.util.NoSuchElementException();
        T data = tail.data;
        removeNode(tail);
        return data;
    }

    /**
     * Внутренний метод: удаляет узел из списка и освобождает его физический слот.
     * Обновляет связи с соседями, nodes, dirtyCount, freeSlots, size и head/tail.
     * Возвращает true, если удаление прошло успешно, false - если узел невалидный или уже удалён.
     *
     * @param node Ссылка на узел для удаления.
     * @return true - если успешно удалён, false - если ссылка невалидна.
     *
     * Если у Node есть prev - обновляет next у предыдущего.
     * Если prev нет - обновляет head.
     * Если у Node есть next - обновляет prev у следующего.
     * Если next нет - обновляет tail.
     */
    private boolean removeNode(Node<T> node) {
        if (node == null || node.index < 0 || node.index >= capacity || nodes[node.index] != node) return false; // проверяем валиден ли узел
        if (node.prev != null) node.prev.next = node.next; else head = node.next; // перекидываем prev/next ссылки, если нет prev — это был head
        if (node.next != null) node.next.prev = node.prev; else tail = node.prev; // если нет next — это был tail
        nodes[node.index] = null; // удаляем ссылку из массива физиков
        if (freeCount >= capacity) // защищаемся от переполнения
            throw new IllegalStateException("freeCount overflow on removeNode! Structure corrupted.");
        freeSlots[freeCount++] = node.index; // добавляет физ индекс в массив freeSlots на будущее
        node.index = -1; // делаем индекс недействительным что-бы второй раз не пройти по тому же адресу в памяти
        size--;
        if (size < 0) throw new IllegalStateException("List size became negative!");
        dirtyCount++;
        return true;
    }

    // --- Доступ и служебные методы ---

    /** Получить по логическому индексу (от 0 до size-1) - (O(n)). */
    public T get(int logicalIndex) {
        accessCount++; // повышаем счетчик обращений
        triggerCompact(); // если структура грязная сработает compact()
        return getNodeByLogicalIndex(logicalIndex).data; // находим позицию элемента среди “живых” в списке (не удалённых) узлов,
        // идёт слева направо по next от head. и возвращаем значение
    }

    /** Изменить по логическому индексу (O(n)). */
    public void set(int logicalIndex, T data) {
        accessCount++;
        triggerCompact();
        getNodeByLogicalIndex(logicalIndex).data = data; // находим узел и записываем новое значение
    }

    /** Получить Node по логическому индексу (O(n)). */
    public Node<T> getNodeByLogicalIndex(int logicalIndex) {
        if (logicalIndex < 0 || logicalIndex >= size) throw new IndexOutOfBoundsException("Index: " + logicalIndex + ", Size: " + size);
        if (logicalIndex < (size >> 1)) {
            Node<T> curr = head; // идем по линии от head через next к нужному индексу
            for (int i = 0; i < logicalIndex; i++) {
                curr = curr.next;
            }
            return curr; // указывает на нужный узел (или на null если структура повреждена)
        } else {
            Node<T> curr = tail; // если идем от tail, то при logicalIndex < size / 2, будет ускорение
            for (int i = size - 1; i > logicalIndex; i--) {
                curr = curr.prev;
            }
            return curr;
        }
    }

    /** Получить Node по физическому индексу в массиве nodes (O(1)) - (от 0 до capacity-1). */
    public Node<T> getNodeByPhysicalIndex(int index) {
        if (index < 0 || index >= capacity) return null; // тут лучше вернуть null
        return nodes[index];
    }

    // --- Массовые/сервисные операции ---

    public int size() { return size; } // возвращает текущее количество живых элементов в списке

    /** Очистка списка */
    public void clear() {
        head = tail = null; // удаляем связи
        for (int i = 0; i < capacity; i++) nodes[i] = null; // нулим все элементы массива nodes
        for (int i = 0; i < capacity; i++) freeSlots[i] = 0; // нулим массив freeSlots
        freeCount = 0; size = 0; dirtyCount = 0; accessCount = 0; // нулим счетчики и метрики
    }

    /** dirtyRatio: показывает степень "разреженности" (грязности) списка от 0 (нет дыр) до 1 (всё удалено) */
    public double dirtyRatio() {
        return (double)dirtyCount / Math.max(1, dirtyCount + size);
    }

    /** Автоматический compact по нагрузке и при накоплении большого числа "грязных" удалений
     * и большого количества обращений (get/set/remove по логическим индексам).
     * Защита от деградации (O(n) вместо O(1)).
     * */
    private void triggerCompact() {
        if (dirtyCount > 0 && accessCount > dirtyCount * ADAPTIVE_FACTOR) {
            compact();
            dirtyCount = 0;
            accessCount = 0;
        }
    }

    /** Выполняет ручной compact() только если dirtyRatio превышает указанный порог, где доля грязи (0.0–1.0) */
     public boolean compact(double threshold) {
        if (dirtyRatio() < threshold) return false;
        compact(); dirtyCount = 0; accessCount = 0;
        return true;
    }

    /**
     * Основной метод уплотнения структуры.
     * Убирает все "дыры" (null в nodes), сдвигает оставшиеся элементы вперёд,
     * пересобирает связи next/prev, актуализирует индексы и очищает freeSlots.
     *
     * — Не изменяет capacity! Только убирает дырки, освобождая их в конце массива nodes.
     * — После вызова: nodes[0..size-1] — живые элементы, nodes[size..capacity-1] — null.
     * — freeSlots[0..freeCount-1] — все свободные индексы.
     */
    public void compact() {
        int newIndex = 0; // позиция куда поместим следующий живой
        Node<T> prev = null; // ссылка на предыдущий элемент для связки (prev/next)

        // проходим по всему массиву nodes
        for (int i = 0; i < capacity; i++) {
            if (nodes[i] != null) { // если в слоте есть живой
                if (i != newIndex) { // и если слот не там где надо (с дырой до него)
                    nodes[newIndex] = nodes[i]; // двигаем элемент вперед в начало массива
                    nodes[i] = null; // чистим старый слот
                }
                Node<T> n = nodes[newIndex]; // берем этот сдвинутый элемент
                n.index = newIndex; // обновляем его физ индекс
                n.prev = prev; // связываем с предыдущим живым
                if (prev != null) prev.next = n; // если есть предыдущий связываем обоих
                else head = n; // иначе - это первый элемент и он становится новым head
                prev = n; // запоминаем его как предыдущий на будущее
                newIndex++; // увеличиваем след свободный индекс для живого
            }
        }
        tail = prev; // последний обработанный живой становится tail
        if (tail != null) tail.next = null; // заканчиваем если не пусто

        // очищаем оставшиеся свободные слоты в nodes и заполняем freeSlots для новых вставок
        freeCount = 0;
        for (int i = newIndex; i < capacity; i++) {
            nodes[i] = null; // чистим остатки
            freeSlots[freeCount++] = i; // добавляем индексы в freeSlots
        }  // Теперь nodes[0..size-1] — живые, nodes[size..capacity-1] — null, freeSlots заполнен и все логические индексы соответствуют физическим.
    }

    /**
     * Уменьшает capacity до текущего size. Удаляет все дыры.
     * Выполняет полную компактизацию и пересоздаёт массив nodes с минимально возможным размером.
     * Очень дорого (новый массив, пересчёт индексов и связей).
     */
    @SuppressWarnings("unchecked")
    public void trimToSize() {
        if (capacity == size) return; // если уже хорошо ну и отлично
        Node<T>[] newNodes = (Node<T>[]) new Node[size]; // новый массив строго по числу живых
        int j = 0;
        for (int i = 0; i < capacity; i++) { // переносим только живых и делаем пересчет индексов
            if (nodes[i] != null) {
                newNodes[j] = nodes[i]; // компактно упаковываем
                newNodes[j].index = j; // даем новый физ индекс
                j++;
            }
        } // После этого newNodes[0..size-1] заполнены живыми элементами

        // пересобираем двусвязные связи head/tail/next/prev
        Node<T> prev = null;
        for (int i = 0; i < size; i++) {
            newNodes[i].prev = prev; // связываем с предыдущим
            if (prev != null) prev.next = newNodes[i];
            else head = newNodes[i]; // первый элемент голова
            prev = newNodes[i];
        }
        tail = prev; // последний хвост
        if (tail != null) tail.next = null; // конец

        // обновляем переменные
        nodes = newNodes;
        freeSlots = new int[size]; // пустой массив для дыр, но без дыр...
        freeCount = 0;
        capacity = size;
        dirtyCount = 0;
    } // теперь capacity == size

    /** Отладочная статистика */
    public void printList() {
        System.out.print("[");
        Node<T> node = head;
        boolean first = true;
        while (node != null) {
            if (!first) System.out.print(", ");
            System.out.print(node.data);
            first = false;
            node = node.next;
        }
        System.out.println("]");
    }

    public void printStats() {
        System.out.printf("size=%d, dirty=%d, freeCount=%d, dirtyRatio=%.2f%%\n",
                size, dirtyCount, freeCount, 100 * dirtyRatio());
    }
}
