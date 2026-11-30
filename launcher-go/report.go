package main

import "fmt"

// reporter recebe as mensagens da atualização. No console elas são impressas;
// na janela gráfica viram texto de status e barra de progresso.
type reporter interface {
	Status(msg string)
	Progress(done, total int, name string)
	ProgressEnd()
}

type consoleReporter struct{}

func (consoleReporter) Status(msg string) { fmt.Println(msg) }
func (consoleReporter) Progress(done, total int, name string) {
	fmt.Printf("\r  [%3d%%] %d/%d  %-50.50s", done*100/total, done, total, name)
}
func (consoleReporter) ProgressEnd() { fmt.Println() }

var rep reporter = consoleReporter{}
