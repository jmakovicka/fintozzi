## App icon

### Prompting

- Android application icon
- Image of a wallet
- Material you design
- 432×432 px
- Alpha channel
- Black background
- No drop shadow

### Postprocessing

Remove the background with the magic wand

Scale down the icon

`magick wallet.png  -resize 306x306 -bordercolor none -border 63 ic_launcher_foreground.png`

Background can be generated using

`magick -size 432x432 xc:white ic_launcher_background.png`