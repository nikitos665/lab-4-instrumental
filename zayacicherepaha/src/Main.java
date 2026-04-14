import java.util.logging.*;

class AnimalThread extends Thread {
    private static final Logger log = Logger.getLogger(AnimalThread.class.getName());
    private String name;
    private int basePriority;
    private int distance = 0;
    private static final int FINISH_LINE = 100;
    private static AnimalThread leader = null;
    private static final Object lock = new Object();

    // Статический блок для настройки логгера (выполняется 1 раз для всех потоков)
    static {
        try {
            // Отключаем родительские обработчики, чтобы избежать дублирования
            log.setUseParentHandlers(false);

            // Настройка консольного обработчика
            ConsoleHandler handler = new ConsoleHandler();
            handler.setFormatter(new SimpleFormatter());
            handler.setLevel(Level.ALL);
            log.addHandler(handler);

            // Устанавливаем уровень логирования
            log.setLevel(Level.INFO);

            log.config("Логгер AnimalThread инициализирован");
        } catch (Exception e) {
            System.err.println("КРИТИЧЕСКАЯ ОШИБКА: Не удалось настроить логгер: " + e.getMessage());
        }
    }

    AnimalThread(String name, int priority) {
        this.name = name;
        this.basePriority = priority;

        log.log(Level.CONFIG, "Создание потока: name={0}, priority={1}", new Object[]{name, priority});

        // Проверка валидности приоритета
        if (priority < Thread.MIN_PRIORITY || priority > Thread.MAX_PRIORITY) {
            log.log(Level.SEVERE, "НЕКОРРЕКТНЫЙ ПРИОРИТЕТ! name={0}, priority={1} (должен быть от {2} до {3})",
                    new Object[]{name, priority, Thread.MIN_PRIORITY, Thread.MAX_PRIORITY});
        }

        this.setName(name);
        this.setPriority(priority);

        log.log(Level.INFO, "Поток создан: {0} с приоритетом {1}", new Object[]{name, priority});
    }

    public void run() {
        log.log(Level.INFO, "{0} начинает гонку! Приоритет: {1}",
                new Object[]{name, getPriority()});

        log.log(Level.FINE, "{0} - стартовая дистанция: {1}", new Object[]{name, distance});

        while (distance < FINISH_LINE) {
            try {
                // ПРОБЛЕМА: Гонка состояния - чтение и запись без синхронизации
                log.log(Level.WARNING, "ПОТЕНЦИАЛЬНАЯ ПРОБЛЕМА: {0} читает distance={1} без синхронизации (race condition)",
                        new Object[]{name, distance});

                // Бежим
                int oldDistance = distance;
                distance += 5;

                log.log(Level.INFO, "{0} пробежал {1} метров (приоритет: {2}) [прогресс: {3}->{4}]",
                        new Object[]{name, distance, getPriority(), oldDistance, distance});

                // Проверка на переполнение дистанции
                if (distance > FINISH_LINE) {
                    log.log(Level.FINE, "{0} перепрыгнул финиш! distance={1}, FINISH_LINE={2}",
                            new Object[]{name, distance, FINISH_LINE});
                }

                // Проверяем и обновляем лидера
                updateLeader();

                // Динамически меняем приоритет
                adjustPriority();

                // Задержка зависит от текущего приоритета
                int delay = calculateDelay();
                log.log(Level.FINE, "{0} засыпает на {1} мс (приоритет: {2})",
                        new Object[]{name, delay, getPriority()});

                Thread.sleep(delay);
                log.log(Level.FINER, "{0} проснулся", name);

            } catch (InterruptedException e) {
                log.log(Level.SEVERE, "{0} был прерван во время сна! Причина: {1}",
                        new Object[]{name, e.getMessage()});
                log.log(Level.FINE, "ПРОБЛЕМА: Флаг прерывания не восстановлен для {0}", name);
                System.out.println(name + " был прерван!");
                return;
            } catch (Exception e) {
                log.log(Level.SEVERE, "КРИТИЧЕСКАЯ ОШИБКА в потоке {0}: {1}",
                        new Object[]{name, e.getMessage()});
                log.log(Level.FINER, "Стек трейс ошибки", e);
                return;
            }
        }

        log.log(Level.INFO, "*** {0} ФИНИШИРОВАЛ! *** Финальная дистанция: {1}",
                new Object[]{name, distance});
        log.log(Level.CONFIG, "Статистика {0}: начальный приоритет={1}, финальный приоритет={2}",
                new Object[]{name, basePriority, getPriority()});
    }

    private void updateLeader() {
        synchronized(lock) {
            log.log(Level.FINER, "{0} пытается обновить лидера (синхронизация)", name);

            int currentDistance = this.distance; // ПРОБЛЕМА: чтение без синхронизации
            int leaderDistance = (leader != null) ? leader.distance : -1;

            if (leader == null || currentDistance > leaderDistance) {
                AnimalThread oldLeader = leader;
                leader = this;
                log.log(Level.INFO, "ЛИДЕР СМЕНИЛСЯ! Старый: {0} (дистанция: {1}), Новый: {2} (дистанция: {3})",
                        new Object[]{oldLeader != null ? oldLeader.name : "null",
                                leaderDistance,
                                leader.name,
                                currentDistance});
            } else {
                log.log(Level.FINER, "{0} не стал лидером (текущий лидер: {1}, дистанция {2} > {3})",
                        new Object[]{name,
                                leader != null ? leader.name : "null",
                                leaderDistance,
                                currentDistance});
            }
        }
    }

    private void adjustPriority() {
        synchronized(lock) {
            if (leader != null) {
                int oldPriority = getPriority();

                if (this == leader) {
                    // Лидер замедляется (низкий приоритет)
                    int newPriority = Math.max(Thread.MIN_PRIORITY, basePriority - 3);
                    this.setPriority(newPriority);

                    log.log(Level.INFO, "{0} (ЛИДЕР) меняет приоритет: {1} -> {2} (ЗАМЕДЛЕНИЕ)",
                            new Object[]{name, oldPriority, newPriority});

                    // ПРОБЛЕМА: Инверсия приоритетов
                    if (newPriority < oldPriority && newPriority < Thread.NORM_PRIORITY) {
                        log.log(Level.WARNING, "ПОТЕНЦИАЛЬНАЯ ИНВЕРСИЯ ПРИОРИТЕТОВ: {0} имеет приоритет {1} (ниже среднего)",
                                new Object[]{name, newPriority});
                    }
                } else {
                    // Отстающий ускоряется (высокий приоритет)
                    int catchUpPriority = Math.min(Thread.MAX_PRIORITY, basePriority + 5);
                    this.setPriority(catchUpPriority);

                    log.log(Level.INFO, "{0} (ОТСТАЮЩИЙ) меняет приоритет: {1} -> {2} (УСКОРЕНИЕ)",
                            new Object[]{name, oldPriority, catchUpPriority});

                    // ПРОБЛЕМА: TOCTOU - проверка и использование с разрывом во времени
                    int leaderDist = leader.distance; // чтение без синхронизации
                    int myDist = this.distance;       // чтение без синхронизации

                    // Если сильно отстал - максимальное ускорение
                    if (leaderDist - myDist > 20) {
                        this.setPriority(Thread.MAX_PRIORITY);
                        log.log(Level.WARNING, "КРИТИЧЕСКОЕ ОТСТАВАНИЕ! {0} отстает на {1} метров! Установлен МАКСИМАЛЬНЫЙ приоритет {2}",
                                new Object[]{name, leaderDist - myDist, Thread.MAX_PRIORITY});
                        log.log(Level.FINE, "ПРОБЛЕМА TOCTOU: distance могли измениться между проверкой ({0},{1}) и установкой приоритета",
                                new Object[]{leaderDist, myDist});
                    }
                }
            } else {
                log.log(Level.FINER, "{0}: нет лидера, приоритет не меняется", name);
            }
        }
    }

    private int calculateDelay() {
        // ПРОБЛЕМА: getPriority() может измениться между вызовами
        int currentPriority = getPriority();
        int baseDelay = 800;
        int priorityFactor = currentPriority * 60;

        // Проверка на переполнение
        if (currentPriority > Integer.MAX_VALUE / 60) {
            log.log(Level.WARNING, "ПОТЕНЦИАЛЬНОЕ ПЕРЕПОЛНЕНИЕ! priority={0}, priorityFactor={1}",
                    new Object[]{currentPriority, priorityFactor});
        }

        int delay = Math.max(baseDelay - priorityFactor, 100);

        log.log(Level.FINER, "{0}: задержка={1} (приоритет={2}, baseDelay={3}, priorityFactor={4})",
                new Object[]{name, delay, currentPriority, baseDelay, priorityFactor});

        // ПРОБЛЕМА: Минимальная задержка может вызвать конкуренцию
        if (delay == 100) {
            log.log(Level.FINE, "{0} имеет минимальную задержку (100 мс) - высокая конкуренция за CPU", name);
        }

        return delay;
    }

    public int getDistance() {
        // ПРОБЛЕМА: Возврат без синхронизации - проблема видимости
        int currentDistance = distance;
        log.log(Level.FINER, "{0}.getDistance() вызван: возвращает {1} (без синхронизации - возможны устаревшие данные)",
                new Object[]{name, currentDistance});
        return currentDistance;
    }

    public static String getLeaderName() {
        // ПРОБЛЕМА: Чтение без синхронизации
        AnimalThread currentLeader = leader;
        String leaderName = currentLeader != null ? currentLeader.name : "Нет лидера";
        log.log(Level.FINER, "getLeaderName() вызван: лидер={0} (без синхронизации)", leaderName);
        return leaderName;
    }
}

class RabbitAndTurtle {
    private static final Logger log = Logger.getLogger(RabbitAndTurtle.class.getName());
    private AnimalThread turtle;
    private AnimalThread rabbit;

    // Статический блок для настройки логгера
    static {
        try {
            log.setUseParentHandlers(false);
            ConsoleHandler handler = new ConsoleHandler();
            handler.setFormatter(new SimpleFormatter());
            handler.setLevel(Level.ALL);
            log.addHandler(handler);
            log.setLevel(Level.INFO);
            log.config("Логгер RabbitAndTurtle инициализирован");
        } catch (Exception e) {
            System.err.println("КРИТИЧЕСКАЯ ОШИБКА: Не удалось настроить логгер: " + e.getMessage());
        }
    }

    RabbitAndTurtle() {
        log.log(Level.INFO, "Инициализация гонки Черепаха vs Заяц");

        // Создаем зверушек
        log.log(Level.FINE, "Создание участников...");
        turtle = new AnimalThread("Черепаха", 4);
        rabbit = new AnimalThread("Заяц", 6);

        // Запускаем мониторинг
        log.log(Level.FINE, "Запуск мониторинга...");
        startMonitoring();

        log.log(Level.INFO, "Старт потоков!");
        turtle.start();
        rabbit.start();

        // ПРОБЛЕМА: Нет проверки успешности старта
        if (!turtle.isAlive() || !rabbit.isAlive()) {
            log.log(Level.SEVERE, "ОШИБКА ЗАПУСКА ПОТОКОВ! Черепаха жива: {0}, Заяц жива: {1}",
                    new Object[]{turtle.isAlive(), rabbit.isAlive()});
        } else {
            log.log(Level.CONFIG, "Оба потока успешно запущены");
        }
    }

    private void startMonitoring() {
        log.log(Level.FINE, "Создание потока-монитора");

        Thread monitor = new Thread(() -> {
            log.log(Level.CONFIG, "Поток-монитор запущен");
            int iteration = 0;

            while (turtle.isAlive() || rabbit.isAlive()) {
                try {
                    iteration++;
                    log.log(Level.FINER, "Монитор: итерация {0}, засыпание на 1 секунду", iteration);
                    Thread.sleep(1000);

                    // ПРОБЛЕМА: Устаревшие данные после сна
                    log.log(Level.FINE, "Монитор: пробуждение после сна - возможно, состояние изменилось");

                    System.out.println("=== СТАТУС ===");
                    String leaderName = AnimalThread.getLeaderName();
                    int turtleDist = turtle.getDistance();
                    int rabbitDist = rabbit.getDistance();
                    int turtlePrio = turtle.getPriority();
                    int rabbitPrio = rabbit.getPriority();

                    log.log(Level.INFO, "МОНИТОР: Лидер={0}, Черепаха={1}м/приор.{2}, Заяц={3}м/приор.{4}",
                            new Object[]{leaderName, turtleDist, turtlePrio, rabbitDist, rabbitPrio});

                    System.out.println("Лидер: " + leaderName);
                    System.out.println("Черепаха: " + turtleDist + "м, приоритет: " + turtlePrio);
                    System.out.println("Заяц: " + rabbitDist + "м, приоритет: " + rabbitPrio);
                    System.out.println("===============");

                    // Проверка на зависание
                    if (iteration > 1 && turtleDist == 0 && rabbitDist == 0) {
                        log.log(Level.WARNING, "ВОЗМОЖНАЯ ПРОБЛЕМА: оба участника на нулевой дистанции после {0} секунд", iteration);
                    }

                } catch (InterruptedException e) {
                    log.log(Level.SEVERE, "Поток-монитор прерван! Причина: {0}", e.getMessage());
                    log.log(Level.FINE, "ПРОБЛЕМА: Флаг прерывания не восстановлен в мониторе");
                    break;
                } catch (Exception e) {
                    log.log(Level.SEVERE, "КРИТИЧЕСКАЯ ОШИБКА в мониторе: {0}", e.getMessage());
                    log.log(Level.FINER, "Стек трейс ошибки монитора", e);
                    break;
                }
            }

            // ПРОБЛЕМА: Нет финального отчета
            log.log(Level.WARNING, "Монитор завершен, но победитель не объявлен!");
            log.log(Level.INFO, "Финальное состояние: Черепаха жива={0}, Заяц жива={1}",
                    new Object[]{turtle.isAlive(), rabbit.isAlive()});

            System.out.println("\n=== ИТОГИ ===");
            System.out.println("Черепаха: " + turtle.getDistance() + " метров");
            System.out.println("Заяц: " + rabbit.getDistance() + " метров");
            System.out.println("Победитель: " + (turtle.getDistance() >= 100 ? "ЧЕРЕПАХА" :
                    rabbit.getDistance() >= 100 ? "ЗАЯЦ" : "НЕТ ПОБЕДИТЕЛЯ"));
        });

        monitor.setDaemon(true);
        log.log(Level.WARNING, "Монитор настроен как DEMON-поток - может быть убит до завершения гонки!");
        monitor.start();
        log.log(Level.FINE, "Поток-монитор запущен (daemon={0})", monitor.isDaemon());
    }
}

public class Main {
    private static final Logger log = Logger.getLogger(Main.class.getName());

    static {
        try {
            // Настройка корневого логгера для Main
            LogManager.getLogManager().reset();
            ConsoleHandler handler = new ConsoleHandler();
            handler.setFormatter(new SimpleFormatter());
            handler.setLevel(Level.ALL);
            Logger rootLogger = Logger.getLogger("");
            rootLogger.addHandler(handler);
            rootLogger.setLevel(Level.INFO);

            log.config("Главный логгер инициализирован");
        } catch (Exception e) {
            System.err.println("КРИТИЧЕСКАЯ ОШИБКА: Не удалось настроить корневой логгер: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        log.log(Level.INFO, "=== ЗАПУСК ПРОГРАММЫ 'ГОНКА ЧЕРЕПАХИ И ЗАЙЦА' ===");
        log.log(Level.CONFIG, "Параметры JVM: Java {0}, доступно процессоров: {1}",
                new Object[]{System.getProperty("java.version"), Runtime.getRuntime().availableProcessors()});

        System.out.println("=== ГОНКА ЧЕРЕПАХИ И ЗАЙЦА ===");
        System.out.println("================================\n");

        long startTime = System.currentTimeMillis();
        log.log(Level.FINE, "Время старта: {0} мс", startTime);

        // ПРОБЛЕМА: Нет обработки сигналов завершения
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            long endTime = System.currentTimeMillis();
            log.log(Level.WARNING, "АВАРИЙНОЕ ЗАВЕРШЕНИЕ ПРОГРАММЫ! Время работы: {0} мс", (endTime - startTime));
            log.log(Level.SEVERE, "Программа завершена принудительно - возможна потеря данных");
        }));

        try {
            new RabbitAndTurtle();
            log.log(Level.INFO, "Гонка запущена, main поток завершается");
            log.log(Level.WARNING, "ПРОБЛЕМА: main не ожидает завершения потоков (отсутствует join)");
        } catch (Exception e) {
            log.log(Level.SEVERE, "КРИТИЧЕСКАЯ ОШИБКА при запуске гонки: {0}", e.getMessage());
            log.log(Level.FINER, "Детали ошибки", e);
            System.exit(1);
        }

        // ПРОБЛЕМА: Main завершается, но потоки продолжают работу
        log.log(Level.FINE, "Main поток завершен. Время выполнения main: {0} мс", (System.currentTimeMillis() - startTime));

        // Небольшая задержка для вывода всех логов перед завершением JVM
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            log.log(Level.FINE, "Задержка main прервана");
        }
    }
}