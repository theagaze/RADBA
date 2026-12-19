# RADBA

Controle o seu projetor ou Android TV pelo celular, pelo Wi-Fi — sem precisar instalar nada no aparelho.

Com o RADBA você vê a tela do projetor ao vivo no celular, usa botões de controle, digita pelo teclado do celular, abre aplicativos, mexe nos arquivos e acompanha como o aparelho está funcionando.

[⬇️ Baixar a versão mais recente](https://github.com/theagaze/RADBA/releases/latest) (arquivo **RADBA-2.8.apk**) · Funciona em celulares com Android 7.0 ou superior

## Para que serve

Muitos projetores e TVs Android vêm com controle remoto ruim, sem teclado e travando. O RADBA transforma o seu celular no controle completo do aparelho: você vê a tela ao vivo, navega pelos menus, digita com facilidade e cuida do aparelho, tudo pela sua rede Wi-Fi. Nada precisa ser instalado no projetor/TV.

## O que dá para fazer

- **Início** — ver a tela do projetor ao vivo no celular; botões de controle (setas, OK, Voltar, Início, Menu e pausar/continuar); digitar texto pelo celular; controlar volume e brilho (com modo noite); atalhos dos seus apps favoritos; apagar e acordar a tela.
- **Apps** — ver os aplicativos instalados, abrir, marcar favoritos, organizar a lista, forçar parada e desinstalar.
- **Arquivos** — ver as pastas do aparelho, enviar e receber arquivos entre o celular e o projetor, criar pasta, renomear, copiar, mover, apagar e instalar aplicativos (APK).
- **Desempenho** — ver como o aparelho está: uso do processador, memória, espaço livre, informações do aparelho e aplicativos em execução; também dá para liberar memória.
- **Vida útil** — cuidados para o projetor durar mais: ajustar a luz da tela, proteger do calor, reduzir esforço do aparelho, ver horas de uso e limpar apps em segundo plano com segurança. Alguns desses recursos pedem permissão avançada no projetor (opcional).
- **Imagem** — ajustar brilho, cores, contraste e filtro quente/modo confortável para os olhos. Alguns ajustes pedem permissão avançada no projetor (opcional).
- **Ajustes** — conectar e parear com o projetor, escolher a qualidade da imagem ao vivo, correções de imagem e um registro de erros para ajudar no diagnóstico (com opção de copiar/compartilhar).
- **Terminal** — área de comandos avançados para quem precisa.
- **Idiomas** — português, inglês, espanhol e alemão (acompanha o idioma do celular).

> A maior parte funciona sem nenhuma configuração especial. Algumas opções avançadas pedem permissão avançada no projetor (opcional).

## Como conectar no projetor ou TV Android

**Antes de começar:** deixe o celular e o projetor/TV na **mesma rede Wi-Fi** e instale o RADBA no celular.

### Android 11 ou mais novo (recomendado)

1. No projetor/TV, abra as **Opções do desenvolvedor** e ative a **Depuração sem fio**.
   - Dica para liberar as opções do desenvolvedor: em **Ajustes > Preferências do dispositivo > Sobre**, toque **7 vezes** em **Compilação**.
2. Toque em **Parear dispositivo com código de pareamento**. Vai aparecer um endereço e um código de 6 números.
3. No RADBA, vá em **Mais > Ajustes > Parear**, digite o endereço e o código e toque em **Parear**.
4. Volte na tela de depuração sem fio do projetor e veja o **endereço principal** que aparece lá.
5. No RADBA, coloque esse endereço em Ajustes, toque em **Salvar** e depois em **Reconectar**.
6. Se aparecer um pedido de permissão na tela do projetor/TV, aceite.

Pronto: a aba **Início** mostra a tela ao vivo.

### Aparelhos mais antigos

1. Ative a depuração nas opções do desenvolvedor do projetor/TV.
2. No RADBA, coloque o endereço do aparelho (o que aparece na tela dele) e toque em **Salvar/Reconectar**. Se aparecer um pedido na tela, aceite.

### Se não conectar

- Confira se o celular e o projetor estão na **mesma rede Wi-Fi**.
- Veja se o pedido de permissão foi aceito **na tela do projetor/TV**.
- O endereço do aparelho pode mudar. Confira o endereço na tela do projetor e toque em **Reconectar**.
- Dica: fixar o endereço do projetor no roteador ajuda a não precisar digitar de novo.

## Download

Baixe a versão mais recente na página de [Releases](https://github.com/theagaze/RADBA/releases/latest) (arquivo **RADBA-2.8.apk**), passe para o celular e abra para instalar.

## Projetos usados (créditos)

- [scrcpy](https://github.com/Genymobile/scrcpy) — espelhamento e controle da tela
- [libadb-android](https://github.com/MuntashirAkon/libadb-android) — conexão com o aparelho
- [sun-security-android](https://github.com/MuntashirAkon/sun-security-android) — suporte de segurança da conexão
- [Conscrypt](https://github.com/google/conscrypt) — segurança usada no pareamento
- [AndroidX Compose e Material 3](https://github.com/androidx/androidx) — interface do app
- [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) — tarefas em segundo plano
- [Poppins](https://github.com/google/fonts/tree/main/ofl/poppins) — fonte do app (Indian Type Foundry, via Google Fonts)
- [MaterialYouNewTab](https://github.com/prem-k-r/MaterialYouNewTab) — referência visual de cores
