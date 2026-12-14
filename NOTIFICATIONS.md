# Recevoir un email quand l'APK est compilé

À chaque compilation, GitHub Actions peut envoyer un email à **othmanemiftah@gmail.com**.
L'email donne le résultat, le tag de la release et le lien pour télécharger l'APK.

Deux secrets sont nécessaires : `MAIL_USERNAME` et `MAIL_PASSWORD`. Le mot de passe n'est
jamais écrit dans le dépôt.

## Étape 1 : activer la validation en deux étapes

1. Ouvrez **myaccount.google.com** sur un téléphone ou un ordinateur.
2. Allez dans **Sécurité**.
3. Activez la **validation en deux étapes** si elle n'est pas déjà active.
   Sans elle, Google ne donne pas de mot de passe d'application.

## Étape 2 : créer le mot de passe d'application

1. Ouvrez **myaccount.google.com/apppasswords**.
2. Écrivez un nom, par exemple `Vendeurs Casa`.
3. Appuyez sur **Créer**.
4. Google affiche un mot de passe de 16 lettres. Copiez-le tout de suite :
   il ne s'affiche plus après.
5. Gardez-le pour l'étape 3. Ne le mettez pas dans un fichier ni dans un message.

## Étape 3 : ajouter les deux secrets dans GitHub

1. Ouvrez le dépôt sur GitHub : **github.com/othmanemiftah-gif/Free-apps**.
2. Allez dans **Settings** puis **Secrets and variables** puis **Actions**.
3. Appuyez sur **New repository secret** et créez le premier secret :
   - **Name** : `MAIL_USERNAME`
   - **Secret** : votre adresse Gmail complète, par exemple `othmanemiftah@gmail.com`
4. Appuyez encore sur **New repository secret** et créez le second secret :
   - **Name** : `MAIL_PASSWORD`
   - **Secret** : le mot de passe de 16 lettres de l'étape 2
5. Appuyez sur **Add secret** pour chacun.

C'est tout. À la prochaine compilation, l'email part automatiquement.

## Bon à savoir

- Sans les deux secrets, l'étape d'email est ignorée. La compilation et la release
  fonctionnent comme avant.
- Si l'email échoue, la compilation n'est pas bloquée.
- Pour tester tout de suite : onglet **Actions**, choisissez **Build APK**, puis
  **Run workflow**.
- Le fichier du workflow est `.github/workflows/android.yml`.
