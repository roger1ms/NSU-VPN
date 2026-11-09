# Шпаргалка: SQLite + FastAPI

Подсматривать сюда, пока пишешь `db.py` и `main.py`. Это справка по синтаксису,
а не готовый код проекта.

---

## Часть 1. SQLite (модуль `sqlite3`)

### Открыть базу

```python
import sqlite3

conn = sqlite3.connect("vpn.db")
```

Файла нет — он создастся сам при первой записи.

Полезные настройки соединения:

```python
conn.row_factory = sqlite3.Row      # читать колонки по имени: row["ip"]
conn.execute("PRAGMA foreign_keys = ON")
```

### Создать таблицу

```python
conn.execute("""
    CREATE TABLE IF NOT EXISTS peers (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        name TEXT NOT NULL,
        public_key TEXT UNIQUE,
        ip TEXT UNIQUE,
        last_seen INTEGER,
        created_at INTEGER
    )
""")
conn.commit()
```

- `IF NOT EXISTS` — не падать, если таблица уже есть.
- `INTEGER PRIMARY KEY AUTOINCREMENT` — счетчик, который сам растет.
- `TEXT NOT NULL` — строка, которую обязательно надо заполнить.
- `UNIQUE` — запрет дубликатов. Попытка вставить повтор вызывает ошибку.

### Вставить строку

```python
conn.execute(
    "INSERT INTO peers (name, public_key, ip) VALUES (?, ?, ?)",
    ("Pixel 6", "key123", "10.9.9.2"),
)
conn.commit()
```

**Знаки `?` — это не украшение.** Так значения подставляются безопасно, без
склейки строк. Никогда не пиши `f"... VALUES ('{name}')"` — это дыра в
безопасности (SQL-инъекция) и поломка на именах с кавычкой.

**`commit()` обязателен.** Без него изменения останутся в памяти и пропадут.
Это ошибка номер один у всех.

### Узнать id только что вставленной строки

```python
cursor = conn.execute("INSERT INTO peers (name) VALUES (?)", ("Pixel 6",))
new_id = cursor.lastrowid      # 1, 2, 3, ...
```

Дает то самое монотонное число для расчета IP.

### Прочитать строки

```python
rows = conn.execute("SELECT id, name, ip FROM peers").fetchall()
for row in rows:
    print(row["id"], row["name"], row["ip"])
```

- `fetchall()` — список всех строк.
- `fetchone()` — первая строка или `None`.
- Из `SELECT` доступны **только** перечисленные колонки. Попросил `name`, а
  читаешь `row["ip"]` — получишь `IndexError`.

### Прочитать одну строку

```python
row = conn.execute(
    "SELECT ip FROM peers WHERE public_key = ?", ("key123",)
).fetchone()

if row is None:
    print("не нашли")
else:
    print("нашли:", row["ip"])
```

Всегда проверяй на `None`: `fetchone()` спокойно возвращает пустоту.

### Изменить и удалить

```python
conn.execute("UPDATE peers SET last_seen = ? WHERE public_key = ?", (111, "key123"))
conn.execute("DELETE FROM peers WHERE id = ?", (5,))
conn.commit()
```

Обязательно следи за `WHERE`. Забыл его в `DELETE` — снес всю таблицу.

### Закрыть

```python
conn.close()
```

---

## Часть 2. FastAPI

### Минимальный сервис

```python
from fastapi import FastAPI

app = FastAPI()

@app.get("/health")
def health():
    return {"status": "ok"}
```

Декоратор `@app.get(...)` вешает функцию на путь. Что вернула функция (словарь,
список) — то и уйдет клиенту как JSON. Превращать вручную ничего не надо.

### Эндпоинты: GET и POST

```python
@app.get("/peers")        # GET  /peers       — только читает
def peers(): ...

@app.post("/register")    # POST /register    — создает/меняет
def register(): ...
```

`GET` — когда ничего не меняем, `POST` — когда меняем состояние.

### Тело запроса (Pydantic)

```python
from pydantic import BaseModel

class RegisterRequest(BaseModel):
    name: str
    public_key: str

@app.post("/register")
def register(body: RegisterRequest):
    return {"got_name": body.name}
```

Класс описывает, какой JSON ждем. FastAPI сам:
1. прочитает тело запроса,
2. проверит типы,
3. создаст объект, где поля доступны как `body.name`.

Пришел мусор — клиент получит `422` с объяснением. Валидацию писать не надо.

Несколько типов полей:

```python
class Thing(BaseModel):
    title: str
    count: int
    ratio: float
    enabled: bool = True     # значение по умолчанию — поле можно не присылать
```

### Параметр из URL (query-строка)

```python
@app.get("/peers")
def peers(public_key: str):
    ...

# вызов: /peers?public_key=key123
```

Правило простое: параметр объявлен в скобках функции как обычный тип (`str`,
`int`) — FastAPI ищет его в URL. Тип BodyModel — ищет в теле запроса.

### Необязательный параметр

```python
@app.get("/peers")
def peers(public_key: str | None = None):
    if public_key is None:
        return {"error": "нужен public_key"}
    ...
```

### Ответ: словарь или список

```python
return {"ip": "10.9.9.2"}                    # объект
return [{"name": "Pixel 6"}, {"name": "X"}]  # массив
return {"peers": [...]}                      # объект с массивом внутри
```

---

## Часть 3. Правила, за которые потом скажешь спасибо

### `def` или `async def`?

Пиши **обычный `def`**, если внутри есть SQLite.

```python
@app.get("/peers")
def peers():          # правильно для работы с базой
    return db.list_peers()
```

```python
@app.get("/peers")
async def peers():    # ОПАСНО: заблокирует весь сервер
    return db.list_peers()
```

`async def` для нас — ловушка. SQLite блокирующий: пока он читает файл, весь
сервер стоит и не отвечает другим клиентам. С обычным `def` FastAPI сам уводит
функцию в отдельный поток, и этой проблемы нет. Правило: **база — значит `def`**.

### Разделение слоев

`main.py` не должен содержать `SELECT`/`INSERT`. Там только HTTP:

```python
# main.py
@app.get("/peers")
def peers(public_key: str):
    db.touch_peer(public_key)     # <<< вся работа с базой — в db.py
    return db.list_peers()
```

### Путь к файлу базы

```python
from pathlib import Path

DB_PATH = Path(__file__).parent / "vpn.db"
```

`__file__` — путь к текущему файлу, `Path(...).parent` — его папка. Так база
создастся рядом с кодом, откуда бы ты ни запустил скрипт.

### Время

```python
import time

now = int(time.time())                       # секунды, целое число
online = (time.time() - last_seen) < 60      # свежее 60 секунд — значит онлайн
```

### Запуск

```powershell
C:\Python314\python.exe -m uvicorn server.main:app --reload --port 8000
```

- `server.main` — файл `server/main.py`,
- `app` — объект `FastAPI()` внутри него,
- `--reload` — перезапуск при правке кода.

### Проверка руками

```powershell
Invoke-RestMethod http://127.0.0.1:8000/health
```

Открыть в браузере `http://127.0.0.1:8000/docs` — интерактивная документация,
можно жать кнопки вместо curl.

---

## Шпаргалка по типовым ошибкам

| Симптом | Причина |
|---|---|
| Данные не сохранились | забыл `conn.commit()` |
| `IndexError: No item with that key` | читаешь колонку, которой нет в `SELECT` |
| `sqlite3.IntegrityError: UNIQUE constraint failed` | вставляешь дубликат туда, где стоит `UNIQUE` |
| `500` и сервер «залип» | написал `async def` и внутри обратился к базе |
| `422` от FastAPI | тело запроса не совпало с Pydantic-моделью |
| `404` | путь в декораторе не совпадает с тем, что дергаешь |
| `405 Method Not Allowed` | дёргаешь POST-путь через GET или наоборот |
| База создается не там | путь собран от текущей папки, а не от `__file__` |
