# RADBA

Controle completo do seu projetor ou Android TV pelo celular — sem instalar nada no aparelho: você vê a tela ao vivo, controla tudo pelo D-pad, digita pelo teclado do celular, abre apps, mexe nos arquivos e ainda acompanha o desempenho dele, tudo pelo Wi-Fi.

[⬇ Baixar a versão mais recente](https://github.com/theagaze/RADBA/releases/latest) • Celular Android 7.0 ou superior

## Para que serve

Projetor e TV Android baratos costumam vir com controle remoto ruim, sem teclado e travando. O RADBA transforma o celular no controle completo desses aparelhos: espelho ao vivo da tela, controle direcional, teclado, gerenciador de apps e arquivos e monitoramento do desempenho — usando apenas a depuração ADB do Android, na sua rede local. Nada precisa ser instalado no projetor/TV.

## Funcionalidades

- **Início** — espelho ao vivo da tela do projetor/TV, D-pad direcional com OK, Voltar, Home, Menu e play/pause, texto ao vivo (você digita no celular e aparece lá), volume, brilho com modo madrugada, função de apagar a tela sem desligar o aparelho e acordar a tela.
- **Apps** — lista com ícones e busca; abrir, favoritar, forçar parada e desinstalar aplicativos.
- **Arquivos** — navegar no armazenamento interno, enviar e baixar arquivos entre celular e projetor, criar pasta, renomear, copiar, mover, apagar e instalar APK pelo celular.
- **Desempenho** — CPU, memória RAM e armazenamento em tempo real (com gráficos), informações do aparelho (modelo, Android, kernel, tempo ligado), lista de processos para encerrar, limpeza de memória e acordar a tela.
- **Ajustes** (em *Mais*) — conexão e pareamento sem fio, porta persistente ADB 5555, espelhamento ao vivo com qualidade automática conforme a rede, correção do vídeo verde (root), preset de voz para o alto-falante (root), brilho virtual e filtro quente (root) e log de erros para diagnóstico.
- **Terminal** (em *Mais*) — shell ADB direto no projetor/TV, com histórico de comandos.
- **Idiomas** — português, inglês, espanhol e alemão, seguindo automaticamente o idioma do celular.

> As funções marcadas com **(root)** precisam de acesso root no projetor/TV. Todo o resto funciona sem root.

## Como conectar no projetor ou TV Android

Pré-requisitos: celular e projetor/TV na **mesma rede Wi-Fi** e o RADBA instalado no celular.

### Android 11 ou mais novo (recomendado)

1. No projetor/TV, abra as **Opções do desenvolvedor** e ative a **Depuração sem fio**.
   - Na maioria das TVs: **Ajustes → Preferências do dispositivo → Sobre** → toque **7 vezes em “Compilação”** para liberar as opções do desenvolvedor.
2. Toque em **Parear dispositivo com código de pareamento**. A tela mostra um endereço `IP:porta` e um código de 6 dígitos.
3. No RADBA, vá em **Mais → Ajustes → Parear (Android 11+)**, digite esse endereço e o código e toque em **Parear**.
4. De volta à tela de depuração sem fio do projetor, anote o **IP:porta principal** (é uma porta diferente da de pareamento).
5. No RADBA, coloque esse IP:porta no campo de endereço em Ajustes, toque em **Salvar** e depois **Reconectar**.
6. Se aparecer o pedido “Permitir depuração” na TV/projetor, escolha **Permitir** com o controle remoto.

Pronto: a aba **Início** abre o espelho ao vivo.

### Aparelhos com porta 5555 (projetores e Android mais antigos)

1. Ative a **Depuração USB** (ou a depuração de rede, se houver) nas opções do desenvolvedor do projetor/TV.
2. No RADBA, coloque `IPdoProjetor:5555` no campo de endereço e toque em **Salvar/Reconectar**. Autorize o pedido na tela do aparelho, se ele aparecer.
3. *Opcional, com root no projetor:* o botão **Porta persistente (5555)** fixa a porta 5555 até mesmo depois de reiniciar o aparelho — e o RADBA reconecta sozinho.

### Se não conectar

- Confira se celular e projetor estão na **mesma rede Wi-Fi**.
- Aceite o pedido de autorização de depuração **na tela do projetor/TV**.
- O endereço IP muda se o roteador atribuir outro IP: confira o endereço na tela de depuração do aparelho (dica: fixe o IP do projetor no roteador).
- Corrigiu o endereço? Toque em **Reconectar** em Ajustes.

## Download

A versão mais recente fica na página de [Releases](https://github.com/theagaze/RADBA/releases/latest): baixe o `RADBA-2.0.apk`, transfira para o celular e abra o arquivo para instalar.

## Projetos usados

- [scrcpy](https://github.com/Genymobile/scrcpy) — espelhamento e controle da tela (servidor embutido no app)
- [libadb-android](https://github.com/MuntashirAkon/libadb-android) — comunicação ADB com o aparelho
- [sun-security-android](https://github.com/MuntashirAkon/sun-security-android) — suporte de segurança para a conexão ADB
- [Conscrypt](https://github.com/google/conscrypt) — criptografia TLS usada no pareamento sem fio do Android 11+
- [AndroidX Compose e Material 3](https://github.com/androidx/androidx) — interface Material You do app
- [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) — trabalho em segundo plano
- [Poppins](https://github.com/google/fonts/tree/main/ofl/poppins) — fonte usada no app (Indian Type Foundry, via Google Fonts)
- [MaterialYouNewTab](https://github.com/prem-k-r/MaterialYouNewTab) — referência visual de cores e tema Material You
