# Cold Mapeador

Projeto Android em Kotlin para configurar perfis de teclado e mouse em jogos mobile.

## Estado inicial
Esta primeira versão estabelece a estrutura Android e uma base de configuração. O mapeamento universal de câmera/mouse não é garantido pelo Android: eventos de mouse e injeção de toques variam por dispositivo, versão e jogo. O serviço de acessibilidade exige ativação manual nas configurações do Android.

## Build
O workflow GitHub Actions em `.github/workflows/android.yml` gera um APK de depuração em cada push para `main`.

## Requisitos
- Android Studio / Android SDK
- Android 8.0 (API 26) ou superior; recomendado Android 11+
