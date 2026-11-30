// Gera o ícone do launcher (launcher-go/winres/icon.png): o dragão da capa na frente do sol, em pixel art 32x32 ampliado para 256x256.
// Uso: cd tools/icone && go run . ../../launcher-go/winres/icon.png
package main

import (
	"image"
	"image/color"
	"image/png"
	"math"
	"os"
)

// mesmo sprite da capa (ui/capa.js): [linha, coluna inicial, coluna final]
var body = [][3]int{{7, 23, 25}, {8, 22, 27}, {9, 12, 18}, {9, 20, 23}, {10, 0, 0}, {10, 9, 21}, {11, 1, 2}, {11, 6, 19}, {12, 3, 7}, {12, 11, 17}, {13, 12, 13}, {13, 16, 17}}
var wingUp = [][3]int{{1, 9, 16}, {2, 8, 16}, {3, 9, 16}, {4, 10, 11}, {4, 13, 16}, {5, 12, 16}, {6, 13, 17}, {7, 14, 17}, {8, 14, 18}}

func rgb(r, g, b uint8) color.RGBA { return color.RGBA{r, g, b, 255} }

func main() {
	const n, scale = 32, 8
	px := make([][]color.RGBA, n)
	for y := range px {
		px[y] = make([]color.RGBA, n)
	}
	sky := []color.RGBA{rgb(84, 62, 158), rgb(110, 80, 178), rgb(146, 98, 190), rgb(190, 116, 180), rgb(228, 144, 164), rgb(246, 176, 150)}
	for y := 0; y < n; y++ {
		for x := 0; x < n; x++ {
			px[y][x] = sky[y*len(sky)/n]
		}
	}
	// sol grande atrás do dragão
	for y := 0; y < n; y++ {
		for x := 0; x < n; x++ {
			d := math.Hypot(float64(x)-16.5, float64(y)-17)
			if d < 10 {
				px[y][x] = rgb(255, 222, 150)
			} else if d < 11.5 {
				px[y][x] = rgb(255, 192, 132)
			}
		}
	}
	// nuvens embaixo
	for x := 0; x < n; x++ {
		h := 27 + int(1.6*math.Sin(float64(x)*0.7))
		for y := h; y < n; y++ {
			px[y][x] = rgb(232, 214, 250)
			if y > h+1 {
				px[y][x] = rgb(196, 170, 236)
			}
		}
	}
	// dragão (sprite de 28 colunas, deslocado para caber)
	dark := rgb(26, 14, 44)
	for _, set := range [][][3]int{body, wingUp} {
		for _, s := range set {
			for x := s[1]; x <= s[2]; x++ {
				px[s[0]+5][x+2] = dark
			}
		}
	}
	// moldura preta de 1 pixel com cantos cortados
	img := image.NewRGBA(image.Rect(0, 0, n*scale, n*scale))
	for y := 0; y < n; y++ {
		for x := 0; x < n; x++ {
			c := px[y][x]
			edge := x == 0 || y == 0 || x == n-1 || y == n-1
			corner := (x < 2 || x > n-3) && (y < 2 || y > n-3)
			switch {
			case corner && (x == 0 || x == n-1 || y == 0 || y == n-1):
				c = color.RGBA{}
			case edge || corner:
				c = rgb(0, 0, 0)
			}
			for dy := 0; dy < scale; dy++ {
				for dx := 0; dx < scale; dx++ {
					img.SetRGBA(x*scale+dx, y*scale+dy, c)
				}
			}
		}
	}
	f, err := os.Create(os.Args[1])
	if err != nil {
		panic(err)
	}
	defer f.Close()
	if err := png.Encode(f, img); err != nil {
		panic(err)
	}
}
