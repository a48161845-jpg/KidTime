# KidTime — время на планшете для брата и сестры

Одно приложение на оба устройства. При первом запуске выбираешь: ПЛАНШЕТ или ТЕЛЕФОН.

## 1. Firebase (бесплатно, 5 минут)
1. https://console.firebase.google.com → Add project (аналитику можно выключить).
2. Build → Realtime Database → Create database (любой регион) → режим **Locked**.
3. Вкладка **Rules**, вставить и нажать Publish:

```
{
  "rules": {
    "f": {
      "$code": {
        ".read": "$code.length >= 10",
        ".write": "$code.length >= 10"
      }
    }
  }
}
```
4. Вкладка **Data**: скопировать адрес базы (вида https://xxxx-default-rtdb.firebaseio.com).

## 2. Сборка APK через GitHub
1. Создай на github.com пустой репозиторий KidTime (Private).
2. В папке проекта (открой её в VS Code), в терминале:
```
git init
git add .
git commit -m "KidTime"
git branch -M main
git remote add origin https://github.com/ТВОЙ_НИК/KidTime.git
git push -u origin main
```
3. На GitHub → вкладка Actions → дождись зелёной галочки (3-5 минут) → открой сборку → внизу Artifacts → KidTime-apk (скачается zip, внутри app-debug.apk).
4. Закинь app-debug.apk на планшет и телефон, установи (разреши установку из неизвестных источников).

## 3. Настройка
Оба устройства: адрес базы + один и тот же код семьи (от 10 символов).
Планшет: кнопки 1-2-3 по порядку, свой пароль, «Запустить».
Телефон: пульт — кто сидит, штрафы, бонусы, блокировка.
