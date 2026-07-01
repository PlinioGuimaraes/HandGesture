# Batimentos — Monitor de biometria pelo acelerômetro

Aplicativo Android que estima, ao mesmo tempo, os **batimentos cardíacos (BPM)**
e a **frequência respiratória (rpm)** usando apenas o **acelerômetro** do próprio
celular, sem sensores externos.

Apoiando o telefone sobre o centro do peito, o acelerômetro capta dois sinais em
bandas de frequência diferentes:

- **Batimentos** (~0,8–4 Hz) — micromovimentos mecânicos de cada batida
  (**sismocardiografia / balistocardiografia**);
- **Respiração** (~0,1–0,6 Hz) — a caixa torácica sobe e desce, inclinando
  lentamente o aparelho e mudando como a gravidade se projeta nos eixos.

O app separa essas duas faixas por filtragem e analisa cada uma isoladamente.
Basta **tocar no coração** para iniciar ou parar a medição.

> ⚠️ **Aviso:** aplicativo educativo/experimental. A precisão depende do
> aparelho, do posicionamento e do repouso do usuário. **Não substitui
> equipamentos médicos** nem deve ser usado para diagnóstico.

## Como usar

1. Instale e abra o app.
2. Deite-se ou fique em repouso.
3. Apoie o celular sobre o centro do peito, com a **tela para cima**.
4. **Toque no coração** e fique parado, respirando normalmente.
5. Após alguns segundos aparecem o **BPM** (batimentos) e o **rpm** (respiração),
   cada um com sua forma de onda e indicador de confiança. Toque no coração de
   novo para parar.

> A tela foi pensada para caber sem rolagem durante a medição — assim você não
> precisa mexer no celular (o que geraria ruído no próprio sinal analisado).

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

### Respiração

O detector de respiração trabalha na banda lenta do mesmo sinal:

1. **Passa-baixas forte** (~0,7 Hz) em cada eixo estima a **gravidade** (remove
   batimentos e ruído, mantém o movimento respiratório).
2. **Inclinação com sinal** `pitch + roll` (via `atan2`) — diferente do módulo
   `√(gx²+gy²)`, o ângulo com sinal **preserva a frequência fundamental** da
   respiração mesmo com o celular quase plano (o módulo retificaria o sinal,
   dobrando a frequência).
3. **Passa-banda ~0,1–0,6 Hz** (6–36 rpm) + detecção de picos com limiar
   adaptativo e período refratário longo.
4. O rpm é a **mediana** dos intervalos entre respirações.

## Estrutura do código

| Arquivo | Responsabilidade |
|---|---|
| `Biquad.kt` | Filtros IIR biquad (passa-alta / passa-baixa). |
| `HeartRateDetector.kt` | Pipeline de detecção de batimentos e cálculo de BPM. |
| `RespirationDetector.kt` | Pipeline de detecção de respiração e cálculo de rpm. |
| `HeartRateSensorManager.kt` | Acesso ao acelerômetro, calibração e alimentação dos dois detectores. |
| `HeartRateViewModel.kt` | Estado da UI (`StateFlow`) para batimentos e respiração. |
| `MainActivity.kt` | Interface em Jetpack Compose (coração como botão, cards de batimentos e respiração com formas de onda). |
| `HeartRateDetectorTest.kt` | Testes do detector cardíaco (75 e 120 BPM). |
| `RespirationDetectorTest.kt` | Testes do detector respiratório (15 e 24 rpm). |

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
