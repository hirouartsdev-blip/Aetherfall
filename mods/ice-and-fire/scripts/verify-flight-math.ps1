param(
    [string]$JavaDirectory = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot\bin'
)

$ErrorActionPreference = 'Stop'
$projectDirectory = Split-Path -Parent $PSScriptRoot
$flightFile = Join-Path $projectDirectory 'common\src\main\java\com\iafenvoy\iceandfire\entity\util\dragon\IafDragonFlightManager.java'
$flightSource = [System.IO.File]::ReadAllText($flightFile)
$distanceStart = $flightSource.IndexOf('double planeDist = Math.sqrt(distX * distX + distZ * distZ);')
if ($distanceStart -lt 0) { throw 'Production flight arithmetic was not found.' }
$distanceEnd = $flightSource.IndexOf('if (dist > 1.0F)', $distanceStart)
if ($distanceEnd -lt 0) { throw 'Production flight arithmetic terminator was not found.' }
$distanceCode = $flightSource.Substring($distanceStart, $distanceEnd - $distanceStart)
$motionLine = $flightSource.Split([char]10) | Where-Object { $_.Contains('.add(MathHelper.clamp(x') } | Select-Object -First 1
if (!$motionLine) { throw 'Production acceleration bounds were not found.' }
$motionStart = $motionLine.IndexOf('.add(') + 5
$motionEnd = $motionLine.LastIndexOf('));')
$motionCode = $motionLine.Substring($motionStart, $motionEnd - $motionStart)

# Compile the actual production arithmetic, extracted above, without loading Minecraft.
# This verifies numerical boundary properties; it is not a gameplay or tick-performance test.
$javaTemplate = @'
public final class FlightMathRegression {
    static double[] distance(float distX, float distY, float distZ) {
        __DISTANCE_CODE__
        return new double[] {distX, distY, distZ, planeDist, dist};
    }
    static double[] acceleration(double x, double y, double z) {
        double motionCap = 0.2D;
        return new double[] {__MOTION_CODE__};
    }
    public static void main(String[] args) {
        float[][] targets = {{0, 100, 0}, {0, -100, 0}, {1, 100, 1},
                {1, -100, 1}, {100, 10, 100}, {0, 0, 0}, {0.0000001f, 100, 0}};
        for (float[] target : targets) {
            double[] result = distance(target[0], target[1], target[2]);
            for (double value : result) {
                if (!Double.isFinite(value)) throw new AssertionError("Non-finite flight distance");
            }
            if (target[0] * result[0] + target[2] * result[2] < 0)
                throw new AssertionError("Vertical damping reversed horizontal direction");
            if (result[1] != target[1]) throw new AssertionError("Vertical target was changed");
            if (target[0] == 0 && target[2] == 0 && result[4] != Math.abs(target[1]))
                throw new AssertionError("Vertical distance was lost");
        }
        double[] capped = acceleration(100, -100, 100);
        for (double value : capped) {
            if (!Double.isFinite(value) || Math.abs(value) > 0.2D)
                throw new AssertionError("Acceleration exceeded either signed cap");
        }
        if (capped[1] >= 0) throw new AssertionError("Descending acceleration lost its sign");
        System.out.println("PASS: 7 target vectors remain finite, preserve vertical distance and do not reverse X/Z.");
        System.out.println("PASS: large positive and negative acceleration stay within 0.2 blocks/tick per axis.");
    }
    static final class MathHelper {
        static float abs(float value) { return Math.abs(value); }
        static float sqrt(float value) { return (float) Math.sqrt(value); }
        static double clamp(double value, double minimum, double maximum) {
            return Math.max(minimum, Math.min(maximum, value));
        }
    }
}
'@
$javaSource = $javaTemplate.Replace('__DISTANCE_CODE__', $distanceCode).Replace('__MOTION_CODE__', $motionCode)
$outputDirectory = Join-Path $projectDirectory 'build\flight-regression'
New-Item -ItemType Directory -Path $outputDirectory -Force | Out-Null
$javaFile = Join-Path $outputDirectory 'FlightMathRegression.java'
[System.IO.File]::WriteAllText($javaFile, $javaSource, [System.Text.UTF8Encoding]::new($false))
& (Join-Path $JavaDirectory 'javac.exe') --release 21 -d $outputDirectory $javaFile
if ($LASTEXITCODE -ne 0) { throw 'Numerical regression compilation failed.' }
$regressionOutput = & (Join-Path $JavaDirectory 'java.exe') -cp $outputDirectory FlightMathRegression 2>&1
if ($LASTEXITCODE -ne 0) { throw ($regressionOutput -join [Environment]::NewLine) }
$regressionOutput
[System.IO.File]::WriteAllLines((Join-Path $projectDirectory 'docs\flight-math-validation.log'), [string[]]$regressionOutput, [System.Text.UTF8Encoding]::new($false))
