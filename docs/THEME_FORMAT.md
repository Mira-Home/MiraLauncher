# Mira's theme format

A Mira theme is a text file that you can read and change with any text editor, perhaps with a wallpaper or two beside it. This page explains
what can be in there. You don't need to know any of it to use themes: you can also set everything up in Mira and save the look.

- [Change a theme in three steps](#change-a-theme-in-three-steps)
- [A small theme](#a-small-theme)
- [What a theme file has](#what-a-theme-file-has)
- [Colors and the palette](#colors-and-the-palette)
- [Variants](#variants)
- [Dark mode](#dark-mode)
- [Wallpapers](#wallpapers)
- [Icon packs](#icon-packs)
- [Other languages](#other-languages)
- [Versions of a theme](#versions-of-a-theme)
- [Older and newer versions of Mira](#older-and-newer-versions-of-mira)
- [All the names](#all-the-names)

## Change a theme in three steps

1. In Mira, go to Settings › Themes, choose one, then tap the menu at the top right, **More about this theme**, and in the menu there **Save to a file**. Any theme will do as a
   start, including the ones that come with Mira. You can also save what you have now with **Save this look**.
2. The file ends in `.miratheme` and is a zip archive. Unpack it (if your computer won't, change the ending to `.zip` first) and open
   `theme.json` with a text editor.
3. Change what you like, and open the result with **Import a theme** in Mira. If your theme has no wallpaper of its own, `theme.json` alone is
   enough. Otherwise pack it and the pictures into a zip archive again.

If Mira cannot read the file, it tells you the line with the mistake. If a name or a value in it is wrong, everything else still works, and the
page of the theme lists what was left out and what you may have meant.

You may write notes in the file, after `//` or between `/*` and `*/`. They're lost when Mira itself changes the theme, for example when you rename it there.

## A small theme

This is a complete theme:

```json
{
  "format": 2,
  "name": "Moss",
  "author": "Your name",
  "version": "1.0",
  "palette": {
    "paper": "#17211A",
    "ink": "#DCE8D8"
  },
  "look": {
    "home": { "labelColor": "$ink", "pageDotsColor": "$ink" },
    "drawer": { "color": "$paper", "labelColor": "$ink" },
    "folders": { "color": "$paper 90%", "labelColor": "$ink" },
    "icons": { "style": "glyph", "tile": "$paper", "glyph": "$ink", "shape": "circle" },
    "dark": { "mode": "always", "color": "$paper" }
  }
}
```

A theme changes only what it names. All else stays the way the user has it.

## What a theme file has

| Name | What it is |
|---|---|
| `format` | The version of this format: `2`. It has nothing to do with the version of your theme |
| `id` | Tells your theme from all others, even if it gets another name. Anything will do, such as `"yourname.moss"`. Keep it the same in every version of the theme |
| `name` | What the theme is called |
| `author` | Who made it |
| `version` | Which version of the theme this is, such as `"1.2"`: see [below](#versions-of-a-theme) |
| `about` | A sentence or two for the page of the theme |
| `variant` | What the look in this file is called if there are variants of it, such as `"Cyan"` |
| `wallpaper` | See [Wallpapers](#wallpapers) |
| `palette` | Colors with a name: see [below](#colors-and-the-palette) |
| `look` | The look itself: see [All the names](#all-the-names) |
| `inDark` | What is different in dark mode: see [Dark mode](#dark-mode) |
| `everythingElse` | With `"default"`, whatever the theme doesn't name goes back to how Mira comes, instead of staying the way the user has it |
| `variants` | See [Variants](#variants) |

All of them can be left out, except that a theme needs a `look` or `variants`. `help` is only the address of this page.

## Colors and the palette

A color is written in one of these ways:

| Written as | What it is |
|---|---|
| `"#1D0F3A"` | Red, green and blue |
| `"#801D0F3A"` | The same, but see-through: the first two digits tell how solid it is, from `00` to `FF` |
| `"$ink"` | The color of that name in the palette |
| `"$ink 60%"` | The same, 60 percent solid |

The palette is there so that you change a color in one place. You choose the names in it.

## Variants

A theme can have several looks that have most in common. A variant only says what is different, so one with other icon colors can be as short as this:

```json
{
  "format": 2,
  "name": "Neon",
  "variant": "Cyan",
  "palette": { "ink": "#F6E3FF", "glyph": "#3DEBFA" },
  "look": {
    "home": { "labelColor": "$ink" },
    "icons": { "style": "glyph", "tile": "#371A70", "glyph": "$glyph" }
  },
  "variants": [
    { "id": "yellow", "name": "Yellow", "palette": { "ink": "#7DF3FF", "glyph": "#FFE14A" } },
    { "id": "round", "name": "Round", "look": { "icons": { "shape": "circle" } } }
  ]
}
```

Each variant can have a `palette`, a `look`, a `wallpaper` and an `inDark` of its own, and all of them are optional. Its `id` tells it from the others, so keep it the same when
you give the variant another name.

## Dark mode

You decide whether and how your theme goes along with dark mode:

- **Leave it to the user.** Say nothing about it. Then Mira darkens the app drawer, folders and the like if the user has dark mode on.
- **Always light or always dark.** Put `"dark": { "mode": "off" }` or `"dark": { "mode": "always" }` into the `look`.
- **Choose the dark colors.** Under `dark` there is a color for all surfaces and one for each of them: see [`dark`](#dark). This is enough for many themes.
- **Change anything.** `inDark` says what else is different while it's dark. Like a variant, it can have a `palette`, a `look` and a `wallpaper`, and only
  names what changes:

```json
{
  "format": 2,
  "name": "Harbor",
  "palette": { "paper": "#F4EFE6", "ink": "#23313D" },
  "wallpaper": "morning.jpg",
  "look": {
    "drawer": { "color": "$paper", "labelColor": "$ink" },
    "icons": { "style": "glyph", "tile": "$paper", "glyph": "$ink" },
    "dark": { "mode": "system" }
  },
  "inDark": {
    "palette": { "paper": "#101820", "ink": "#E8DCC4" },
    "wallpaper": "night.jpg"
  }
}
```

Here, two other colors in the palette are all it takes to give the drawer, its names and the icons their dark side. `"mode": "system"` has dark mode follow
the phone, and `"mode": "time"` a clock. If the theme leaves that out, the user's own setting counts.

- A surface that has another color in `inDark` is shown in exactly that color. For all others, the colors under `dark` apply.
- `mode`, `from` and `to` only count in the `look` itself, not in `inDark`.
- A variant without an `inDark` uses the one of the theme, on top of what is different in the variant. If it has one, that counts instead. With
  `"inDark": "none"` nothing else changes in the dark.
- If users change something while such a theme is on, it holds for the half they changed it in. What both halves have in common changes in both.
- Mira only swaps the wallpaper as long as the one of the theme is still there.

The page of the theme has a switch to look at both. Without writing anything, you get the same if you set Mira up for the dark, tap **Save this look** and choose
**The dark mode of** your theme.

## Wallpapers

`"wallpaper": "forest.jpg"` is a picture of that name beside `theme.json`, in the same archive. JPEG, PNG and WebP work.

`"wallpaper": "mira:neon"` is one of the wallpapers that Mira paints itself, in the size of each screen: `mira:glass`, `mira:ink`, `mira:chalk`, `mira:mira`, `mira:aurora`,
`mira:dune`, `mira:ridge`, `mira:forest`, `mira:blossom`, `mira:lagoon`, `mira:neon`, `mira:blueprint` or `mira:retro`.

A variant that names no wallpaper has the one of the theme. With `"wallpaper": "none"` it has none.

## Icon packs

A theme can name an icon pack that it is made for, but never brings it along:

```json
"icons": { "pack": { "package": "com.example.iconpack", "name": "Example Icons" } }
```

`package` is the name of the pack in the app store: it's in the address of its page. Users who don't have the pack see its `name` and a button that leads to it.
The theme works without it, and starts to use it as soon as it's installed. That's why it makes sense to choose a `style` that goes with the theme, too.

With `"pack": "none"`, icons are shown without any pack. A theme that says nothing about packs leaves the user's alone.

## Other languages

The names in this format, such as `drawer` or `color`, are the same in every language, so a theme works everywhere. What people read can be translated:
`name`, `about`, `variant` and the `name` of a variant. Instead of one text, write one for each language:

```json
"about": { "en": "For bright days", "de": "Für helle Tage", "pt-BR": "Para dias claros" }
```

Mira shows the one for the language of the phone. If there is none, it takes the English one, or else the first. If your variants have such names, give them an
`id` as well.

## Versions of a theme

When you change a theme that others already use, give it a higher `version` and keep its `id`. Whoever opens the new file is told which version they
have and which one this is, and can update theirs. Variants that they have added themselves stay.

A version can be written however you like. What counts are the numbers in it, from left to right: `1.10` comes after `1.9`.

## Older and newer versions of Mira

- Names in this format are never changed or taken away, so a theme that works today also works in later versions of Mira.
- Later versions of Mira may know more names. If a theme uses one that your Mira doesn't know, it leaves that out, tells you so, and uses the rest. It
  stays in the file, even if you change the theme in Mira.
- `format` goes up only if older versions could not make sense of a theme at all. They then say that they're too old for it.
- Themes saved with Mira 0.4, which had a format of its own, still work. Mira turns them into this one when you change them. The other way round, Mira
  0.4 can't use themes in this format, and says so. To let it know, Mira puts a second small file into the archive, `mira-theme.json`. You can leave that out.
- Mira also reads `.novatheme` files.

## All the names

These go into `look`, in groups. The last column is how it is in Mira if nobody has changed it.

### Shapes

| Name | Shape |
|---|---|
| `default` | The shape that the phone gives icons |
| `circle`, `square`, `pentagon`, `hexagon`, `heptagon`, `octagon` | What the name says |
| `hexagon-tall` | A hexagon that stands on its tip |
| `polygon` | With as many sides as `polygonSides` says |
| `star` | With as many points as `starPoints` says |
| `squircle` | Between a square and a circle |
| `rounded` | A square with round corners |
| `teardrop` | A circle with one corner |
| `cylinder`, `flower`, `pebble`, `vessel` | Roughly what the name says |
| `crop` | A square with its corners cut off |
| `custom` | Each corner its own way: see `cornerTopLeft` and the others |
| `pack` | The shape that the icon pack uses |


### `home`

The home screen.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `iconSize` | Size of the icons, in percent | 10 to 400 | `100` |
| `iconSizeAsHome` | Has no effect here | `true`, `false` | `false` |
| `labels` | Whether names are shown | `true`, `false` | `true` |
| `labelSize` | Size of the names | 1 to 100 | `13` |
| `labelColor` | Color of the names | a color | `#FFFFFF` |
| `labelShadow` | Shadow behind the names | `true`, `false` | `true` |
| `labelFont` | Font of the names, as Android calls it | `sans-serif-condensed`, `sans-serif`, `sans-serif-light`, `sans-serif-medium`, `sans-serif-black`, `serif`, `monospace`, `casual`, another name that Android knows, `phone:` and the file of a font that came with the phone, or `own:` and the name of one that the user added. One that is not there looks like the usual font | `sans-serif-condensed` |
| `labelOneLine` | Long names are cut off rather than wrapped | `true`, `false` | `true` |
| `pageDots` | What tells the pages apart | `dots`, `circle`, `line`, `none` | `dots` |
| `pageDotsColor` | Its color | a color | `#FFFFFF` |
| `searchBarColor` | Color of the search bar | a color | `#F2FFFFFF` |
| `searchBarRadius` | How round its corners are | 0 to 200 | `28` |
| `searchBarOutline` | A thin line around it | `true`, `false` | `false` |
| `searchBarShadow` | A shadow below it | `true`, `false` | `false` |
| `searchBarOneColor` | Its logo and every button take the color of its text | `true`, `false` | `false` |
| `searchBarGlass` | The glass of the search bar. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `searchBarGlassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `searchBarGlassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `searchBarGlassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `searchBarGlassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |

### `dock`

The dock.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `iconSize` | Size of the icons, in percent | 10 to 400 | `100` |
| `iconSizeAsHome` | Icons are as large as on the home screen, whatever `iconSize` says | `true`, `false` | `false` |
| `labels` | Whether names are shown | `true`, `false` | `false` |
| `labelSize` | Size of the names | 1 to 100 | `13` |
| `labelColor` | Color of the names | a color | `#FFFFFF` |
| `labelShadow` | Shadow behind the names | `true`, `false` | `true` |
| `labelFont` | Font of the names, as Android calls it | `sans-serif-condensed`, `sans-serif`, `sans-serif-light`, `sans-serif-medium`, `sans-serif-black`, `serif`, `monospace`, `casual`, another name that Android knows, `phone:` and the file of a font that came with the phone, or `own:` and the name of one that the user added. One that is not there looks like the usual font | `sans-serif-condensed` |
| `labelOneLine` | Long names are cut off rather than wrapped | `true`, `false` | `true` |
| `color` | What lies behind the icons. `#00000000` is nothing | a color | `#00000000` |
| `radius` | How round its corners are | 0 to 200 | `0` |
| `corners` | Which of its corners are round | a list of `top-left`, `top-right`, `bottom-right`, `bottom-left` | all of them |
| `shadow` | A shadow above it | `true`, `false` | `false` |
| `glass` | The glass of the dock. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |
| `border` | How thick the line around the dock is, in dp | 0 to 8 | `0` |
| `borderColor` | Its color. `"auto"` is one that suits | a color, `"auto"` | `auto` |

### `drawer`

The app drawer.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `iconSize` | Size of the icons, in percent | 10 to 400 | `100` |
| `iconSizeAsHome` | Icons are as large as on the home screen, whatever `iconSize` says | `true`, `false` | `false` |
| `labels` | Whether names are shown | `true`, `false` | `true` |
| `labelSize` | Size of the names | 1 to 100 | `13` |
| `labelColor` | Color of the names | a color | `#202124` |
| `labelShadow` | Shadow behind the names | `true`, `false` | `false` |
| `labelFont` | Font of the names, as Android calls it | `sans-serif-condensed`, `sans-serif`, `sans-serif-light`, `sans-serif-medium`, `sans-serif-black`, `serif`, `monospace`, `casual`, another name that Android knows, `phone:` and the file of a font that came with the phone, or `own:` and the name of one that the user added. One that is not there looks like the usual font | `sans-serif-condensed` |
| `labelOneLine` | Long names are cut off rather than wrapped | `true`, `false` | `true` |
| `color` | What lies behind the apps | a color | `#F5FFFFFF` |
| `card` | Apps lie on a card | `true`, `false` | `false` |
| `cardForEach` | Each app has a card of its own | `true`, `false` | `false` |
| `cardColor` | Color of the cards | a color | `#FFFFFF` |
| `searchColor` | Color of the search bar | a color, `"auto"` | `auto` |
| `searchRadius` | How round its corners are | 0 to 200 | `23` |
| `searchOutline` | A thin line around it | `true`, `false` | `false` |
| `searchShadow` | A shadow below it | `true`, `false` | `false` |
| `searchOneColor` | Every button in it takes the color of its text | `true`, `false` | `false` |
| `feedColor` | Color of Mira's own page beside the home screen. `"auto"` is the color of the app drawer | a color, `"auto"` | `auto` |
| `tabs` | How the open tab is marked: only by its name, by a line under capital letters, by a short line, by a filled shape, by an outline, or by a dot | `plain`, `classic`, `line`, `bubble`, `outline`, `dot` | `plain` |
| `glass` | The glass of the app drawer. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |

### `folders`

Folders.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `iconSize` | Size of the icons, in percent | 10 to 400 | `100` |
| `iconSizeAsHome` | Icons are as large as on the home screen, whatever `iconSize` says | `true`, `false` | `false` |
| `labels` | Whether names are shown | `true`, `false` | `true` |
| `labelSize` | Size of the names | 1 to 100 | `13` |
| `labelColor` | Color of the names | a color | `#202124` |
| `labelShadow` | Shadow behind the names | `true`, `false` | `false` |
| `labelFont` | Font of the names, as Android calls it | `sans-serif-condensed`, `sans-serif`, `sans-serif-light`, `sans-serif-medium`, `sans-serif-black`, `serif`, `monospace`, `casual`, another name that Android knows, `phone:` and the file of a font that came with the phone, or `own:` and the name of one that the user added. One that is not there looks like the usual font | `sans-serif-condensed` |
| `labelOneLine` | Long names are cut off rather than wrapped | `true`, `false` | `true` |
| `preview` | What a folder's icon shows | `grid`, `grid-9`, `stack`, `fan`, `line`, `ring-5`, `ring-9`, `first`, `none` | `grid` |
| `shape` | Shape of the icon: one of the [shapes](#shapes), or `none` | a shape, `none` | `circle` |
| `shapeSquircle` | How round a squircle is | 0 to 100 | `44` |
| `shapeRounded` | How round the corners of a rounded square are | 0 to 50 | `22` |
| `shapeTeardrop` | How round the tip of a teardrop is | 0 to 50 | `12` |
| `shapeCylinder` | How high the ends of a cylinder are | 5 to 50 | `20` |
| `shapeHexagon` | How round the corners of a hexagon are | 0 to 50 | `0` |
| `shapeOctagon` | The same for an octagon | 0 to 50 | `0` |
| `shapePentagon` | The same for a pentagon | 0 to 50 | `0` |
| `shapeHeptagon` | The same for a heptagon | 0 to 50 | `0` |
| `shapeHexagonTall` | The same for a hexagon that stands on its tip | 0 to 50 | `0` |
| `shapePolygon` | The same for a polygon | 0 to 50 | `0` |
| `shapeStar` | How round the points of a star are | 0 to 50 | `8` |
| `shapeFlower` | How deep the petals of a flower are | 2 to 30 | `10` |
| `shapeCrop` | How much of the corners is cut off | 4 to 40 | `16` |
| `shapeCustom` | How large the corners of the custom shape are | 10 to 100 | `44` |
| `polygonSides` | How many sides a polygon has | 3 to 12 | `6` |
| `starPoints` | How many points a star has | 3 to 12 | `5` |
| `starDepth` | How far the notches of a star go in, in percent | 10 to 75 | `45` |
| `flowerPetals` | How many petals a flower has | 3 to 12 | `4` |
| `vesselBars` | How many bars a vessel is made of | 2 to 6 | `3` |
| `teardropPoint` | Which corner of a teardrop is its point: 0 top left, 1 top right, 2 bottom right, 3 bottom left | 0 to 3 | `2` |
| `pebble` | Which of many pebbles it is | 0 to 100 | `0` |
| `shapeTurn` | How far the shape is turned clockwise, in degrees. Circles and teardrops stay as they are | 0 to 180 | `0` |
| `iconColor` | Color of the icon | a color | `#CCFFFFFF` |
| `iconLikeWindow` | The icon has the color of the open folder | `true`, `false` | `false` |
| `iconOutline` | A thin line around the icon | `true`, `false` | `false` |
| `iconOutlineWidth` | How thick that line is, in percent of a thin one | 25 to 400 | `100` |
| `iconKeepsInside` | The small icons are cut off where the shape of the folder ends | `true`, `false` | `true` |
| `color` | Color of an open folder | a color | `#F5FFFFFF` |
| `radius` | How round its corners are | 0 to 200 | `24` |
| `shadow` | A shadow below it | `true`, `false` | `true` |
| `onCard` | A folder that fills the screen lies on a card, with the home screen behind it | `true`, `false` | `false` |
| `edges` | Lines along the edges of a folder that splits the screen | `true`, `false` | `true` |
| `edgeColor` | Color of those lines. `"auto"` goes with the color of the folder | a color, `"auto"` | `auto` |
| `iconOutlineColor` | Color of the line around the icon. `"auto"` is white that lets a lot through | a color, `"auto"` | `auto` |
| `iconGlass` | The glass of the icon. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `iconGlassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `iconGlassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `iconGlassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `iconGlassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |
| `glass` | The glass of the open folder. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |
| `border` | How thick the line around the open folder is, in dp | 0 to 8 | `0` |
| `borderColor` | Its color. `"auto"` is one that suits | a color, `"auto"` | `auto` |
| `style` | How folders open: in a window, on the whole screen or between two halves of it. \* | `window`, `immersive`, `split` | `window` |
| `opening` | The animation with which they open. \* | `zoom`, `pop`, `circle`, `fade`, `slide`, `unfold`, `flip`, `none` | `zoom` |
| `openingTime` | How long that takes, in milliseconds. \* | 0 to 10000 | `340` |
| `name` | The name is in the open folder. \* | `true`, `false` | `true` |
| `nameAt` | Where. \* | `top`, `bottom` | `bottom` |
| `grayBehind` | What is behind an open folder loses its colors. \* | `true`, `false` | `true` |

\* Stays as the user has it unless the theme says something about it, even with `everythingElse`.

### `icons`

App icons.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `pack` | The icon pack: see [above](#icon-packs) | an icon pack, `"none"` | `none` |
| `style` | `glyph` draws all icons in one color, `liquid`, `glass-color` and `glass` make them of glass, `studio` makes them as [`iconStudio`](#iconstudio) says | `normal`, `glyph`, `liquid`, `glass-color`, `glass`, `studio` | `normal` |
| `themed` | Android's own themed icons, on Android 13 and newer. Only with the style `normal` | `true`, `false` | `false` |
| `themeEveryApp` | Apps that bring no themed icon get one as well | `true`, `false` | `true` |
| `tile` | With the style `glyph`: what icons are drawn on | a color | `#F4F2EC` |
| `glyph` | With the style `glyph`: what they are drawn in | a color | `#202124` |
| `manyTiles` | Each icon gets the closest of the six colors below, instead of `tile` | `true`, `false` | `false` |
| `tile1` | The first of them | a color | `#D9552F` |
| `tile2` | The second | a color | `#E98A3C` |
| `tile3` | The third | a color | `#F0B445` |
| `tile4` | The fourth | a color | `#4E9A8E` |
| `tile5` | The fifth | a color | `#2F6072` |
| `tile6` | The sixth. It should be a quiet one: icons without a color get it | a color | `#6A3B2A` |
| `shape` | One of the [shapes](#shapes) | a shape | `default` |
| `shapeSquircle` | How round a squircle is | 0 to 100 | `44` |
| `shapeRounded` | How round the corners of a rounded square are | 0 to 50 | `22` |
| `shapeTeardrop` | How round the tip of a teardrop is | 0 to 50 | `12` |
| `shapeCylinder` | How high the ends of a cylinder are | 5 to 50 | `20` |
| `shapeHexagon` | How round the corners of a hexagon are | 0 to 50 | `0` |
| `shapeOctagon` | The same for an octagon | 0 to 50 | `0` |
| `shapePentagon` | The same for a pentagon | 0 to 50 | `0` |
| `shapeHeptagon` | The same for a heptagon | 0 to 50 | `0` |
| `shapeHexagonTall` | The same for a hexagon that stands on its tip | 0 to 50 | `0` |
| `shapePolygon` | The same for a polygon | 0 to 50 | `0` |
| `shapeStar` | How round the points of a star are | 0 to 50 | `8` |
| `shapeFlower` | How deep the petals of a flower are | 2 to 30 | `10` |
| `shapeCrop` | How much of the corners is cut off | 4 to 40 | `16` |
| `shapeCustom` | How large the corners of the custom shape are | 10 to 100 | `44` |
| `polygonSides` | How many sides a polygon has | 3 to 12 | `6` |
| `starPoints` | How many points a star has | 3 to 12 | `5` |
| `starDepth` | How far the notches of a star go in, in percent | 10 to 75 | `45` |
| `flowerPetals` | How many petals a flower has | 3 to 12 | `4` |
| `vesselBars` | How many bars a vessel is made of | 2 to 6 | `3` |
| `teardropPoint` | Which corner of a teardrop is its point: 0 top left, 1 top right, 2 bottom right, 3 bottom left | 0 to 3 | `2` |
| `pebble` | Which of many pebbles it is | 0 to 100 | `0` |
| `shapeTurn` | How far the shape is turned clockwise, in degrees. Circles and teardrops stay as they are | 0 to 180 | `0` |
| `cornerTopLeft` | A corner of the custom shape | `circle`, `squircle`, `rounded`, `square`, `cut`, `scoop` | `rounded` |
| `cornerTopLeftSize` | How large it is, in percent of half the icon. 0: as `shapeCustom` says | 0 to 100 | `0` |
| `cornerTopRight` | Another | `circle`, `squircle`, `rounded`, `square`, `cut`, `scoop` | `rounded` |
| `cornerTopRightSize` | How large it is, in percent of half the icon. 0: as `shapeCustom` says | 0 to 100 | `0` |
| `cornerBottomRight` | Another | `circle`, `squircle`, `rounded`, `square`, `cut`, `scoop` | `rounded` |
| `cornerBottomRightSize` | How large it is, in percent of half the icon. 0: as `shapeCustom` says | 0 to 100 | `0` |
| `cornerBottomLeft` | Another | `circle`, `squircle`, `rounded`, `square`, `cut`, `scoop` | `rounded` |
| `cornerBottomLeftSize` | How large it is, in percent of half the icon. 0: as `shapeCustom` says | 0 to 100 | `0` |
| `missingShape` | For apps that are not installed: one of the [shapes](#shapes), or `same` as the others | a shape, `same` | `hexagon` |
| `shadow` | A shadow below icons | `true`, `false` | `false` |
| `preferRound` | Older apps show their round icon, if they have one | `true`, `false` | `false` |
| `reshape` | Older icons are put into the shape, too | `true`, `false` | `true` |
| `sameSize` | Icons that are drawn larger or smaller than others are evened out | `true`, `false` | `true` |
| `maskOthers` | Apps that the icon pack does not cover are made to match it | `true`, `false` | `true` |
| `frames` | How they are: `fill` enlarges them, `continue` paints what could lie beyond their edges, `match` puts a plain color behind them, `pack` uses the pack's own frame. Without an icon pack, the first three do the same for older icons, with the icon shape as their frame | `fill`, `continue`, `match`, `none`, `pack` | `fill` |
| `fillSize` | With `continue`: size of the icon in its frame, in percent | 10 to 100 | `90` |
| `fillBorder` | With `continue`: what becomes of a border that the icon has | `keep`, `remove`, `continue` | `keep` |
| `fillGrain` | With `continue`: how much texture is added | `none`, `light`, `full` | `full` |
| `fillBehind` | With `continue`: what lies behind an icon that has no background | `pale`, `pack`, `color` | `pale` |
| `fillColor` | With `"fillBehind": "color"`: which color | a color | `#FFFFFF` |
| `opening` | The animation with which apps open. Stays as the user has it unless the theme says something about it, even with `everythingElse` | `system`, `reveal`, `scale`, `circle`, `slide-up`, `slide-left`, `blink`, `fade`, `none` | `system` |

### `iconStudio`

How icons are drawn with `"style": "studio"` in [`icons`](#icons). The colors `tile`, `glyph` and `tile1` to `tile6` are the ones from there.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `background` | What the symbol is drawn on: `keep` leaves icons whole, `color` is `tile`, `many` the closest of `tile1` to `tile6`, `same` the background the icon has, `own` the icon's main color, `deep` and `pale` a dark and a light shade of it | `keep`, `none`, `color`, `many`, `same`, `own`, `deep`, `pale` | `color` |
| `glass` | The background is glass that the wallpaper can be seen through | `true`, `false` | `false` |
| `glassOpacity` | How opaque that glass is, in percent | 5 to 95 | `40` |
| `glassBlur` | How blurred what is behind it is: 50 is usual | 0 to 100 | `50` |
| `glassBend` | How much that is bent at the edges: 50 is usual | 0 to 100 | `50` |
| `glassShine` | How much light is on it: 50 is usual | 0 to 100 | `50` |
| `symbol` | Color of the symbol: `own` keeps all of its colors, `main` is only the icon's main one, `color` is `glyph`, `tile` that of the background | `own`, `main`, `color`, `tile` | `color` |
| `outline` | Only the outline of the symbol is drawn | `true`, `false` | `false` |
| `outlineWidth` | How thick it is | 2 to 16 | `7` |
| `symbolSize` | In percent | 50 to 160 | `100` |
| `relief` | `carved` is cut into the background | `flat`, `raised`, `carved`, `glow` | `flat` |
| `reliefDepth` | How deep that is, or how far it glows | 0 to 100 | `50` |
| `edge` | What the background has around it | `none`, `line`, `glow` | `none` |
| `edgeWidth` | How thick it is | 1 to 12 | `4` |
| `edgeColor` | Its color. `auto` is that of the symbol | a color, `"auto"` | `auto` |
| `texture` | What the icon is made of. `wallpaper` cuts it out of the wallpaper | `none`, `paper`, `leather`, `fabric`, `wood`, `metal`, `stone`, `wallpaper` | `none` |
| `textureOn` | What has the texture | `both`, `tile`, `symbol` | `both` |
| `textureSize` | How large the grain is | 0 to 100 | `50` |
| `textureStrength` | How much of it can be seen | 0 to 100 | `60` |
| `filter` | What happens to the colors at the end | `none`, `pastel`, `vivid`, `mono`, `invert`, `vintage`, `sunset`, `forest`, `ice`, `candy` | `none` |
| `filterOn` | What it happens to | `both`, `tile`, `symbol` | `both` |
| `filterStrength` | In percent | 0 to 100 | `100` |

### `widgets`

What widgets of other apps look like. Mira replaces their background and has their text and symbols take on the color of the names in folders
(`folders.labelColor`). A widget without a background does not get one. If the icons are of glass (`icons.style`), small drawings in widgets, such
as those of the weather, are too. Photos, and widgets that are drawn as one picture, stay as they are. Whoever applies the theme can turn all of
this off.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `style` | Whether widgets go with the theme. A theme that does not say gets `theme` | `own` (as their apps made them), `theme`, `glass` (clear), `glass-color` | `theme` |
| `radius` | How round their corners are | 0 to 200 | `16` |
| `color` | Color of cards in the style of the theme. `"auto"` is that of open folders | a color, `"auto"` | `auto` |
| `glass` | The glass of cards. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |
| `border` | How thick the line around cards is, in dp | 0 to 8 | `0` |
| `borderColor` | Its color. `"auto"` is one that suits | a color, `"auto"` | `auto` |

### `menus`

Menus.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `color` | Color of the menus that open when an icon is held | a color | `#FFFFFF` |
| `radius` | How round their corners are | 0 to 200 | `16` |
| `glass` | The glass of menus. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |
| `border` | How thick the line around menus is, in dp | 0 to 8 | `0` |
| `borderColor` | Its color. `"auto"` is one that suits | a color, `"auto"` | `auto` |

### `search`

The search page.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `color` | Behind the search results | a color | `#F6F6F8` |
| `darkColor` | The same in dark mode | a color | `#16181D` |
| `radius` | How round the cards with results are | 0 to 200 | `24` |
| `window` | Search is a window rather than the whole screen. Stays as the user has it unless the theme says something about it, even with `everythingElse` | `true`, `false` | `false` |
| `glass` | The glass of the search page. `same` goes with everything else, `color` is glass in its own color | `same`, `none`, `clear`, `smoky`, `color` | `same` |
| `glassClear` | How much is seen through it, in percent. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is. -1: as everywhere else | -1 to 100 | `-1` |
| `glassBend` | How much it is bent at the edges. -1: as everywhere else | -1 to 100 | `-1` |
| `glassShine` | How much light is on it. -1: as everywhere else | -1 to 100 | `-1` |

### `badges`

Notification badges.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `style` | `number` tells how many notifications there are, `icon` shows theirs | `off`, `number`, `dot`, `icon` | `off` |
| `position` | In which corner of the icon | `top-left`, `top-right`, `bottom-right`, `bottom-left` | `top-right` |
| `size` | Size, in percent | 10 to 400 | `100` |
| `radius` | How round they are: 100 is a circle | 0 to 100 | `100` |
| `outline` | A thin line around them | `true`, `false` | `false` |
| `color` | Their color | a color | `#D93025` |
| `colorOfIcon` | They have the color of the app's icon instead | `true`, `false` | `true` |
| `textColor` | Color of the number | a color, `"auto"` | `auto` |
| `outlineColor` | Color of the line | a color, `"auto"` | `auto` |
| `outlineWidth` | How thick the line is, in percent of a thin one | 25 to 400 | `100` |

### `dark`

Dark mode.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `mode` | When it is dark. `time` is from one time of the day to another, `sun` from sunset to sunrise | `off`, `always`, `system`, `time`, `sun` | `system`, or `off` before Android 10 |
| `from` | With `time`: when it begins | a time, as in `"21:30"` | `20:00` |
| `to` | With `time`: when it ends | a time, as in `"21:30"` | `07:00` |
| `appliesTo` | What is dark then | a list of `search-bar`, `drawer`, `drawer-icon`, `folders`, `search`, `menus` | all of them |
| `color` | Whatever has no color of its own below has this one | a color | `#121212` |
| `black` | All of it is pure black, whatever its colors are | `true`, `false` | `false` |
| `blackExcept` | Names of settings that keep their color, such as `["dark.dock"]` | a list of names | none |
| `dock` | Color of the dock | a color, `"auto"` | `auto` |
| `searchBar` | Color of the search bar on the home screen | a color, `"auto"` | `auto` |
| `drawer` | Color of the app drawer | a color, `"auto"` | `auto` |
| `drawerCard` | Color of the cards in it | a color, `"auto"` | `auto` |
| `drawerSearch` | Color of its search bar | a color, `"auto"` | `auto` |
| `folderIcon` | Color of a folder's icon | a color, `"auto"` | `auto` |
| `folders` | Color of an open folder | a color, `"auto"` | `auto` |
| `menus` | Color of the menus | a color, `"auto"` | `auto` |
| `feed` | Color of Mira's own page beside the home screen | a color, `"auto"` | `auto` |

### `all`

Everything at once.

| Name | What it is | Can be | Usually |
|---|---|---|---|
| `glass` | Panels look like glass. Menus, open folders and widgets of light glass turn dark over a dark wallpaper | `true`, `false` | `false` |
| `glassKind` | What that glass is like: clear, smoky or in the color of each part | `clear`, `smoky`, `color` | `color` |
| `glassClear` | How much is seen through it, in percent. -1: as much as the colors let through | -1 to 100 | `-1` |
| `glassBlur` | How blurred that is: 50 is usual | 0 to 100 | `50` |
| `glassBend` | How much it is bent at the edges: 50 is usual | 0 to 100 | `50` |
| `glassShine` | How much light is on it: 50 is usual | 0 to 100 | `50` |
| `oneColor` | The app drawer, folders, menus and search take shades of this color. `auto` leaves them as they are | a color, `"auto"` | `auto` |
| `wallpaperColors` | Colors are taken from the wallpaper | `true`, `false` | `false` |
| `wallpaperColorsExcept` | Names of settings that keep their color, such as `["home.labelColor"]` | a list of names | none |
