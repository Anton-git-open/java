package org.example;
import java.util.*;

public class DirtyListStressTest {
    public static void main(String[] args) {
        final int N = 100_000;
        final int REMOVE_CNT = N / 10;
        final int INSERT_CNT = REMOVE_CNT;
        final Random random = new Random(42);

        // --- 0. Индексы дыр для удаления (по убыванию для честности сравнения) ---
        TreeSet<Integer> removeIdxSet = new TreeSet<>(Comparator.reverseOrder());
        while (removeIdxSet.size() < REMOVE_CNT) removeIdxSet.add(random.nextInt(N));
        int[] removeIdx = removeIdxSet.stream().mapToInt(Integer::intValue).toArray();

        // --- 1. Заполнение коллекций ---
        DirtyList<Integer> myList = new DirtyList<>();
        ArrayList<Integer> arrayList = new ArrayList<>(N);
        LinkedList<Integer> linkedList = new LinkedList<>();
        for (int i = 0; i < N; i++) {
            myList.add(i);
            arrayList.add(i);
            linkedList.add(i);
        }

        // --- 2. get/set по индексам (каждые 10_000) ---
        long t0 = System.nanoTime();
        for (int i = 0; i < N; i += 10_000) {
            int val = myList.get(i);
            myList.set(i, val + 1);
        }
        long t1 = System.nanoTime();

        long t2 = System.nanoTime();
        for (int i = 0; i < N; i += 10_000) {
            int val = arrayList.get(i);
            arrayList.set(i, val + 1);
        }
        long t3 = System.nanoTime();

        long t4 = System.nanoTime();
        for (int i = 0; i < N; i += 10_000) {
            int val = linkedList.get(i);
            linkedList.set(i, val + 1);
        }
        long t5 = System.nanoTime();

        System.out.printf("get/set по индексам (каждые 10_000):\n");
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 3. Удаление дыр по индексам ---
        ArrayList<Integer> arrayListCopy = new ArrayList<>(arrayList);
        LinkedList<Integer> linkedListCopy = new LinkedList<>(linkedList);

        t0 = System.nanoTime();
        for (int idx : removeIdx) arrayListCopy.remove(idx);
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        for (int idx : removeIdx) linkedListCopy.remove(idx);
        t3 = System.nanoTime();

        // Для DirtyList — удаление по физическим индексам:
        int[] physIdx = new int[REMOVE_CNT];
        int filled = 0;
        for (int i = 0; i < N && filled < REMOVE_CNT; i++) {
            if (myList.getNodeByPhysicalIndex(i) != null) {
                physIdx[filled++] = i;
            }
        }
        t4 = System.nanoTime();
        myList.remove(physIdx); // удаление
        t5 = System.nanoTime();

        System.out.printf("\nУдаление %d дыр:\n", REMOVE_CNT);
        System.out.printf("DirtyList:         %.2f ms\n", (t5 - t4) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t3 - t2) / 1e6);

        // --- 4. Вставка по дыркам (addLast кладёт в дырки) ---
        int[] insertIdx = removeIdx.clone();
        Arrays.sort(insertIdx);

        t0 = System.nanoTime();
        for (int i = 0; i < INSERT_CNT; i++) {
            myList.add(10_000_000 + i);
        }
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        for (int i = INSERT_CNT - 1; i >= 0; i--) {
            int idx = insertIdx[i];
            if (idx > arrayListCopy.size()) idx = arrayListCopy.size();
            arrayListCopy.add(idx, 10_000_000 + i);
        }
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        for (int i = INSERT_CNT - 1; i >= 0; i--) {
            int idx = insertIdx[i];
            if (idx > linkedListCopy.size()) idx = linkedListCopy.size();
            ListIterator<Integer> it = linkedListCopy.listIterator(idx);
            it.add(10_000_000 + i);
        }
        t5 = System.nanoTime();

        System.out.printf("\nВставка по дыркам (add по дырявым индексам):\n");
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 5. Массовое добавление (addAll) ---
        List<Integer> bulk_ = new ArrayList<>();
        for (int i = 0; i < INSERT_CNT; i++) bulk_.add(1_000_000 + i);

        t0 = System.nanoTime();
        myList.addAll(bulk_);
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        arrayListCopy.addAll(bulk_);
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        linkedListCopy.addAll(bulk_);
        t5 = System.nanoTime();

        System.out.printf("\naddAll (массовое добавление %d элементов):\n", INSERT_CNT);
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 6. Компакт и trimToSize ---
        t0 = System.nanoTime();
        myList.compact();
        myList.trimToSize();
        t1 = System.nanoTime();
        System.out.printf("\ncompact + trimToSize DirtyList: %.2f ms\n", (t1 - t0) / 1e6);

        // --- 7. Удаление по значению (существующие значения) ---
        int[] existingVals = new int[1000];
        for (int i = 0; i < 1000; i++) existingVals[i] = 10_000_000 + i;

        t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) myList.remove((Object)existingVals[i]);
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        for (int i = 0; i < 1000; i++) arrayListCopy.remove((Object)existingVals[i]);
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        for (int i = 0; i < 1000; i++) linkedListCopy.remove((Object)existingVals[i]);
        t5 = System.nanoTime();

        System.out.printf("\nremove(value) (1000 реально существующих элементов):\n");
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 8. Вставка в конец ---
        t0 = System.nanoTime();
        for (int i = 0; i < 10000; i++) myList.add(2_000_000 + i);
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        for (int i = 0; i < 10000; i++) arrayListCopy.add(2_000_000 + i);
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        for (int i = 0; i < 10000; i++) linkedListCopy.addLast(2_000_000 + i);
        t5 = System.nanoTime();

        System.out.printf("\nВставка 10_000 элементов в конец:\n");
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 9. Удаление по Node<T> (рандомные позиции) ---
        Random rnd_ = new Random(123);
        ArrayList<DirtyList.Node<Integer>> nodeRefs = new ArrayList<>();

        for (int i = 0; i < myList.size(); i++) {
            nodeRefs.add(myList.getNodeByLogicalIndex(i));
        }

        // Для ArrayList и LinkedList — получаем значения для удаления
        ArrayList<Integer> nodeValues = new ArrayList<>();
        for (DirtyList.Node<Integer> n : nodeRefs) {
            nodeValues.add(n.data);
        }

        // --- DirtyList: remove(Node<T>) ---
        t0 = System.nanoTime();
        int removed = 0;
        for (int i = 0; i < nodeRefs.size(); i += 20) {
            DirtyList.Node<Integer> node = nodeRefs.get(i);
            if (node != null && node.data != null) {
                myList.remove(node);
                removed++;
            }
        }
        t1 = System.nanoTime();
        System.out.printf("\nDirtyList удаление по Node<T> (каждый 20-й): %d элементов, %.2f ms\n", removed, (t1-t0)/1e6);

        // --- ArrayList: remove(value) (каждый 20-й) ---
        removed = 0;
        t2 = System.nanoTime();
        for (int i = 0; i < nodeValues.size(); i += 20) {
            Integer val = nodeValues.get(i);
            // remove(value) удаляет первое вхождение
            if (arrayListCopy.remove(val)) removed++;
        }
        t3 = System.nanoTime();
        System.out.printf("ArrayList: remove(value) (каждый 20-й): %d элементов, %.2f ms\n", removed, (t3-t2)/1e6);

        // --- LinkedList: remove(value) (каждый 20-й) ---
        removed = 0;
        t4 = System.nanoTime();
        for (int i = 0; i < nodeValues.size(); i += 20) {
            Integer val = nodeValues.get(i);
            if (linkedListCopy.remove(val)) removed++;
        }
        t5 = System.nanoTime();
        System.out.printf("LinkedList: remove(value) (каждый 20-й): %d элементов, %.2f ms\n", removed, (t5-t4)/1e6);


        // --- 10. Компакт и trimToSize ---
        t0 = System.nanoTime();
        myList.compact();
        myList.trimToSize();
        t1 = System.nanoTime();
        System.out.printf("\ncompact + trimToSize DirtyList: %.2f ms\n", (t1 - t0) / 1e6);

        // --- 11. removeFirst/removeLast ---
        t0 = System.nanoTime();
        for (int i = 0; i < 1000; i++) myList.removeFirst();
        for (int i = 0; i < 1000; i++) myList.removeLast();
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        for (int i = 0; i < 1000; i++) arrayListCopy.remove(0);
        for (int i = 0; i < 1000; i++) arrayListCopy.remove(arrayListCopy.size() - 1);
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        for (int i = 0; i < 1000; i++) linkedListCopy.removeFirst();
        for (int i = 0; i < 1000; i++) linkedListCopy.removeLast();
        t5 = System.nanoTime();

        System.out.printf("\nremoveFirst/removeLast (по 1000 раз):\n");
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 12. Очистка и повторное наполнение ---
        t0 = System.nanoTime();
        myList.clear();
        for (int i = 0; i < N; i++) myList.add(i);
        t1 = System.nanoTime();

        t2 = System.nanoTime();
        arrayListCopy.clear();
        for (int i = 0; i < N; i++) arrayListCopy.add(i);
        t3 = System.nanoTime();

        t4 = System.nanoTime();
        linkedListCopy.clear();
        for (int i = 0; i < N; i++) linkedListCopy.add(i);
        t5 = System.nanoTime();

        System.out.printf("\nОчистка и повторное наполнение (%d элементов):\n", N);
        System.out.printf("DirtyList:         %.2f ms\n", (t1 - t0) / 1e6);
        System.out.printf("ArrayList:         %.2f ms\n", (t3 - t2) / 1e6);
        System.out.printf("LinkedList:        %.2f ms\n", (t5 - t4) / 1e6);

        // --- 13. Статистика ---
        System.out.println("\nСтатистика DirtyList после всех операций:");
        myList.printStats();
    }
}

