# Firma permanente da Codespaces

Usare un Codespace di DriveNav, non DriveHome. Non committare chiavi o password. Non generare nuovamente una chiave esistente. Conservare una copia privata cifrata del keystore e password in luogo sicuro prima di eliminare il Codespace.

Nel terminale:
```bash
umask 077
mkdir -p "$HOME/.drivenav-signing"
keytool -genkeypair -keystore "$HOME/.drivenav-signing/drivenav.p12" -storetype PKCS12 -alias drivenav -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=DriveNav, O=Archimede Projects"
keytool -list -v -keystore "$HOME/.drivenav-signing/drivenav.p12" -alias drivenav
```
Scegliere password robusta al prompt; PKCS12 usa la stessa password per chiave e store. Annotare SHA256 certificato pubblico senza due punti, in minuscolo. Configurare in Settings > Secrets and variables > Actions i tre repository secrets DRIVENAV_KEYSTORE_BASE64, DRIVENAV_STORE_PASSWORD, DRIVENAV_KEY_PASSWORD, e la repository variable DRIVENAV_CERT_SHA256. Per ottenere Base64 utilizzare base64 -w0 "$HOME/.drivenav-signing/drivenav.p12" nel proprio terminale privato; non inviarla in chat. Evitare screenshot. Non salvare Base64 nel repository. Se gh secret set autorizzato, preferire pipe diretta: base64 -w0 "$HOME/.drivenav-signing/drivenav.p12" | gh secret set DRIVENAV_KEYSTORE_BASE64 --repo archimede-projects/DriveNav. Se 403 usare UI GitHub. Non rigenerare chiave. Dopo configurazione aprire Actions > Android CI > Run workflow > publish=true su main. Verificare successo e asset Releases prima di installare.
