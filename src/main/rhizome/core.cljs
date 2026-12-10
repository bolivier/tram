(ns rhizome.core
  (:require [rhizome.behaviors :as behaviors]
            [rhizome.mount :as mount]))

(defn init []
  (behaviors/register! behaviors/bind)
  (behaviors/register! behaviors/text)
  (behaviors/register! behaviors/show)
  (behaviors/register! behaviors/props)
  (behaviors/register! behaviors/class)
  (behaviors/register! behaviors/debug)
  (behaviors/register! behaviors/on-click)
  (behaviors/register! behaviors/on-submit)
  (behaviors/register! behaviors/on-input)
  (behaviors/register! behaviors/on-mount)
  (behaviors/register! behaviors/on-drop)
  (behaviors/register! behaviors/on-dragover)
  (mount/mount!)
  (mount/observe!))
