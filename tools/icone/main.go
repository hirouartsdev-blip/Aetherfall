// Gera os ícones do launcher em launcher-go/winres/: o dragão da capa na frente do sol, em pixel art.
// O desenho é feito em 32x32 e cada tamanho é gerado separado, sem suavização (pixel exato),
// para o Windows não precisar redimensionar e borrar. O de 16 px tem redução própria que preserva o dragão.
// Uso: cd tools/icone && go run main.go ../../launcher-go/winres
package main

import (
	"fmt"
	"image"
	"image/color"
	"image/png"
	"math"
	"os"
	"path/filepath"
)

const n = 32

// mesmo sprite da capa (ui/capa.js): [linha, coluna inicial, coluna final]
var body = [][3]int{{7, 23, 25}, {8, 22, 27}, {9, 12, 18}, {9, 20, 23}, {10, 0, 0}, {10, 9, 21}, {11, 1, 2}, {11, 6, 19}, {12, 3, 7}, {12, 11, 17}, {13, 12, 13}, {13, 16, 17}}
var wingUp = [][3]int{{1, 9, 16}, {2, 8, 16}, {3, 9, 16}, {4, 10, 11}, {4, 13, 16}, {5, 12, 16}, {6, 13, 17}, {7, 14, 17}, {8, 14, 18}}

func rgb(r, g, b uint8) color.RGBA { return color.RGBA{r, g, b, 255} }

var (
	dark  = rgb(26, 14, 44)
	black = rgb(0, 0, 0)
	clear = color.RGBA{}
)

// art desenha o ícone base 32x32.
func art() [n][n]color.RGBA {
	var px [n][n]color.RGBA
	sky := []color.RGBA{rgb(84, 62, 158), rgb(110, 80, 178), rgb(146, 98, 190), rgb(190, 116, 180), rgb(228, 144, 164), rgb(246, 176, 150)}
	for y := 0; y < n; y++ {
		for x := 0; x < n; x++ {
			px[y][x] = sky[y*len(sky)/n]
			d := math.Hypot(float64(x)-16.5, float64(y)-17) // sol grande atrás do dragão
			if d < 10 {
				px[y][x] = rgb(255, 222, 150)
			} else if d < 11.5 {
				px[y][x] = rgb(255, 192, 132)
			}
		}
	}
	for x := 0; x < n; x++ { // nuvens embaixo
		h := 27 + int(1.6*math.Sin(float64(x)*0.7))
		for y := h; y < n; y++ {
			px[y][x] = rgb(232, 214, 250)
			if y > h+1 {
				px[y][x] = rgb(196, 170, 236)
			}
		}
	}
	for _, set := range [][][3]int{body, wingUp} {
		for _, s := range set {
			for x := s[1]; x <= s[2]; x++ {
				px[s[0]+5][x+2] = dark
			}
		}
	}
	return px
}

// frame aplica a moldura preta (1 pixel da arte, proporcional ao tamanho) com cantos cortados.
func frame(img *image.RGBA, size int) {
	t := max(1, size/n)
	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			ex, ey := x < t || x >= size-t, y < t || y >= size-t
			edge := ex || ey
			corner := ex && ey
			near := (x < 2*t || x >= size-2*t) && (y < 2*t || y >= size-2*t)
			switch {
			case corner:
				img.SetRGBA(x, y, clear)
			case edge || (near && size >= 24):
				img.SetRGBA(x, y, black)
			}
		}
	}
}

// nearest amplia/reduz o desenho base sem misturar cores.
func nearest(px [n][n]color.RGBA, size int) *image.RGBA {
	img := image.NewRGBA(image.Rect(0, 0, size, size))
	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			img.SetRGBA(x, y, px[y*n/size][x*n/size])
		}
	}
	frame(img, size)
	return img
}

// half16 reduz 32 -> 16: bloco 2x2 vira dragão se tiver dragão; senão, a cor que mais aparece no bloco.
func half16(px [n][n]color.RGBA) *image.RGBA {
	img := image.NewRGBA(image.Rect(0, 0, 16, 16))
	for y := 0; y < 16; y++ {
		for x := 0; x < 16; x++ {
			cnt := map[color.RGBA]int{}
			var best color.RGBA
			hasDragon := false
			for dy := 0; dy < 2; dy++ {
				for dx := 0; dx < 2; dx++ {
					c := px[2*y+dy][2*x+dx]
					if c == dark {
						hasDragon = true
					}
					cnt[c]++
					if cnt[c] > cnt[best] {
						best = c
					}
				}
			}
			if hasDragon {
				best = dark
			}
			img.SetRGBA(x, y, best)
		}
	}
	frame(img, 16)
	return img
}

func save(img *image.RGBA, p string) {
	f, err := os.Create(p)
	if err != nil {
		panic(err)
	}
	defer f.Close()
	if err := png.Encode(f, img); err != nil {
		panic(err)
	}
	fmt.Println(p)
}

func main() {
	dir := os.Args[1]
	px := art()
	save(half16(px), filepath.Join(dir, "icon-16.png"))
	for _, s := range []int{24, 32, 48, 64, 128, 256} {
		save(nearest(px, s), filepath.Join(dir, fmt.Sprintf("icon-%d.png", s)))
	}
}
