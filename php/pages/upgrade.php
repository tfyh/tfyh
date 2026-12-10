<?php
/**
 * tools-for-your-hobby
 * https://www.tfyh.org
 * Copyright  2023-2025  Martin Glade
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 * http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

use Control\Runner;
use Data\Audit;
use Data\Config;
use Data\DatabaseConnector;
use Data\Formatter;
use Util\FileHandler;
use Util\I18n;

/**
 * The application software upgrade page.
 */

// ===== initialize
$userRequestedFile = __FILE__;
include_once "../../tfyh/init/init.php";
$runner = Runner::getInstance();
$dbc = DatabaseConnector::getInstance();
$i18n = I18n::getInstance();
$config = Config::getInstance();
$config->load();
$appName = $config->appName;

// checking the current installation
$installedPath = "../../usr/installed";
$currentLocalPath = "$installedPath/current";
$previousLocalPath = "$installedPath/previous";
$currentServerVersion = intval($runner->getCurrentApplicationVersion("upgrade.php"));
$config->localApplicationVersion();

// ===== start page output
echo $runner->pageStart();

if (! isset($_GET["upgrade"])) {
    echo "<h3>" . $i18n->t("w2PJel|Upgrade of the %1 applic...", $config->getItem(".framework.app.name")->valueStr()) . "</h3>";
    echo "<p>" . $i18n->t("YYlWr8|The upgrade unpacks the ...") . "</p>";
    if ($currentServerVersion == 0)
        echo "<h4>" . $i18n->t("BwU3GN|No server version found....") . "</h4>";
    else
        echo "<p>" . $i18n->t("Current version at server") . " <b>" . $currentServerVersion . "</b></p>";
    echo "<p>" . $i18n->t("ZC5KSz|Currently installed:") . " <b>" . $config->appFileArchive . "</b><br>" .
        $i18n->t("qC9XHB|Installed on:") . " <b>" . Formatter::microTimeToString(
            floatval(filemtime($config->appFileArchive)), $config->language()) . "</b></p>";
    echo "<p>" . $i18n->t("9dBgWW|An upgrade cannot be und...") . "</p>";
    echo "<p>" . $i18n->t("d0xnMU|Please note: the process...") . "</p>";
    if ($currentServerVersion > $config->appFileArchive) {
        echo "<form action='?upgrade=1' method='post'>\n <input type='submit' class='formButton' value='" .
            $i18n->t("M4MjRw|Update to version - %1", $currentServerVersion) . "' /> </form>";
    } else
        echo "<p>" . $i18n->t("Your server is up to date.") . "</p>";
} else {
    
    $upgradePath = $config->getItem(".framework.app.upgrade_url")->valueStr();
    $appSourceName = $appName . $currentServerVersion . ".zip";
    $appSourcePath =  $upgradePath . "/" . $appSourceName;

    // check loaded modules
    // ==============================================================================================
    $referenceModules = ["bz2","calendar","Core","ctype","curl","date","dom","exif","fileinfo","filter","ftp",
            "gd","gettext","hash","iconv","json","libxml","mbstring","mysqli","openssl","pcre","pdo_mysql",
            "PDO","Phar","posix","Reflection","session","SimpleXML","SPL","standard","tokenizer","xml",
            "xmlreader","xmlwriter","xsl","zip","zlib"
    ];
    $thisServerModules = get_loaded_extensions();
    $missing = [];
    foreach ($referenceModules as $referenceModule) {
        $contained = false;
        foreach ($thisServerModules as $thisServerModule) {
            $contained = $contained || (strcmp($thisServerModule, $referenceModule) == 0);
        }
        if (! $contained)
            $missing[] = $referenceModule;
    }
    echo "<p>" . $i18n->t("kfB6Rx|Installed PHP modules ch...");
    if (count($missing) > 0) {
        echo "<br>" . $i18n->t("4SVUF8|The following modules ar...") . "<br>";
        foreach ($missing as $m)
            echo "'" . $m . "', ";
        echo $i18n->t("HxsB1x|It is possible that %1 a...", $config->appName) . "</p>";
    } else
        $i18n->t("Zg9SKd|ok") . "</p>";
    
    // fetch program source
    // ==============================================================================================
    echo "<p>" . $i18n->t("Bwa5WS|Loading the source code ...") . ": " . $appSourcePath . " ...<br>";
    file_put_contents($appSourceName, file_get_contents($appSourcePath));
    $archiveSize = filesize($appSourceName);
    echo " ... " . $i18n->t("HAqb4l|completed. File size") . ": " . $archiveSize . ".</p>";
    if ($archiveSize < 1000) {
        echo "<p>" . $i18n->t("uuZ8U8|The size of the source c...") . "</p></body></html>";
        exit(); // really exit. No test case left over.
    }

    // Open zip archive
    // ==============================================================================================
    echo "<p>" . $i18n->t("NgKZWV|Checking code archive") . " ... ";
    // move archive to usr path
    rename($appSourceName, $installedPath . "/" . $appSourceName);
    $zip = new ZipArchive();
    $res = $zip->open($installedPath . "/" . $appSourceName);
    if ($res !== TRUE) {
        echo $i18n->t("7rViLS|Opening the code archive...") . "</p>";
        unlink($installedPath . "/" . $appSourceName);
        $runner->endScript();
    }

    // Delete server side files.
    // ==============================================================================================
    echo "<p>" . $i18n->t("rve23X|Deleting old code") . " ...<br>";
    // delete other code
    $toplevelDirs = scandir("../..");
    foreach ($toplevelDirs as $topLevelDir) {
        $keep = in_array($topLevelDir, ["..", ".", "usr", "var"]);
        if (!$keep) {
            echo $topLevelDir . " ... ";
            FileHandler::rrmdir("../..$topLevelDir");
        }
    }
    echo "<br>" . $i18n->t("ag2Cwk|Done") . "</p>";
    
    // Unpack source files and move the source archives
    // ==============================================================================================
    echo "<p>" . $i18n->t("GuEiQo|Unpacking and copying th...") . "</p>";
    $zip->extractTo("../..");
    $zip->close();
    // current to previous
    rename($currentLocalPath . "/" . $config->appFileArchive, $previousLocalPath . "/" . $config->appFileArchive);
    // installed to current
    rename($installedPath . "/" . $appSourceName, $currentLocalPath . "/" . $appSourceName);

    // Set directory access rights and audit the upgrade result.
    // ==============================================================================================
    $audit = new Audit();
    $audit->setDirectoriesAccessRights($runner->appRoot, 0, false);
    $audit->runAudit();
    echo "<h5>" . $i18n->t("RHFSbA|Checking the result") . "</h5>";
    echo "<p>" . $i18n->t("RGjcvy|Done. For the audit prot...") . '</p>';

    // update the installation timestamp
    // ==============================================================================================
    file_put_contents("../tfyh/install/lastUpgrade", Formatter::microTimeToString(microtime(true)));
    
    // ==============================================================================================
    // initialize the version, if the respective script is available.
    // ==============================================================================================
    if (file_exists("../../tfyh/init/initVersion.php")) {
        include "../../tfyh/init/initVersion.php";
    }
}
$runner->endScript();
