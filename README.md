# Batimentos — Monitor de batimentos cardíacos pelo acelerômetro

Aplicativo Android que estima os **batimentos cardíacos (BPM)** usando o
**acelerômetro** do próprio celular, sem sensores externos.

A ideia se baseia na **sismocardiografia / balistocardiografia**: quando você
apoia o telefone sobre o centro do peito, cada batimento produz um
micromovimento mecânico que o acelerômetro consegue captar. O app filtra esse
sinal, detecta os picos correspondentes a cada batida e calcula a frequência
cardíaca.

> ⚠️ **Aviso:** aplicativo educativo/experimental. A precisão depende do
> aparelho, do posicionamento e do repouso do usuário. **Não substitui
> equipamentos médicos** nem deve ser usado para diagnóstico.

## Como usar

1. Instale e abra o app.
2. Deite-se ou fique em repouso.
3. Apoie o celular sobre o centro do peito, com a **tela para cima**.
4. Toque em **Iniciar medição** e fique parado, respirando normalmente.
5. Após alguns segundos o BPM aparece, junto com um indicador de confiança e a
   forma de onda captada.

## Como funciona (pipeline de sinal)

O processamento é inspirado no algoritmo de **Pan-Tompkins** (usado em ECG),
adaptado para o sinal do acelerômetro:

1. **Magnitude** do vetor de aceleração `√(x²+y²+z²)` — independe da orientação.
2. **Passa-banda** (~0,8–4 Hz) para remover a gravidade/respiração (baixa
   frequência) e o ruído (alta frequência). Implementado com filtros biquad
   (`Biquad.kt`).
3. **Derivada + elevação ao quadrado** para realçar os picos e torná-los
   positivos.
4. **Integração por janela móvel** (150 ms) para suavizar a energia de cada
   pulso.
5. **Limiar adaptativo** (estimativas SPKI/NPKI de sinal e ruído) + **período
   refratário** (300 ms → máx. 200 BPM) para marcar cada batimento.
6. O BPM é a **mediana** dos últimos intervalos entre batimentos; a **confiança**
   vem da consistência desses intervalos (coeficiente de variação).

As janelas de tempo são medidas em nanossegundos (a partir de
`SensorEvent.timestamp`), então o detector tolera variações na taxa de
amostragem do sensor. A taxa real é medida numa breve calibração inicial e usada
para projetar os filtros.

## Estrutura do código

| Arquivo | Responsabilidade |
|---|---|
| `Biquad.kt` | Filtros IIR biquad (passa-alta / passa-baixa). |
| `HeartRateDetector.kt` | Pipeline de detecção de batimentos e cálculo de BPM. |
| `HeartRateSensorManager.kt` | Acesso ao acelerômetro e calibração da taxa. |
| `HeartRateViewModel.kt` | Estado da UI (`StateFlow`). |
| `MainActivity.kt` | Interface em Jetpack Compose (coração pulsante, BPM, forma de onda). |
| `HeartRateDetectorTest.kt` | Testes com sinal sintético (75 e 120 BPM). |

## Compilar e executar

Requisitos: **Android Studio** (ou o **Android SDK** + JDK 17).

```bash
# Compilar o APK de debug
./gradlew assembleDebug

# Instalar em um dispositivo/emulador conectado
./gradlew installDebug

# Rodar os testes unitários do detector
./gradlew test
```

O APK gerado fica em `app/build/outputs/apk/debug/app-debug.apk`.

> É necessário um `local.properties` apontando para o SDK
> (`sdk.dir=/caminho/para/Android/sdk`). O Android Studio cria isso
> automaticamente ao abrir o projeto.

## Tecnologias

- Kotlin, Jetpack Compose (Material 3)
- `SensorManager` / `TYPE_ACCELEROMETER`
- Arquitetura MVVM (`ViewModel` + `StateFlow`)
- Min SDK 24 · Target SDK 34
