(ns rhizome.mount-test
  (:require [cljs.test :refer [deftest is]]
            [rhizome.behaviors :as behaviors]
            [rhizome.mount :as sut]
            [rhizome.test-utils :as tu])
  (:require-macros [rhizome.macros :refer [with-html]]))

(def ^:private probe-attribute
  :rhizome.core/probe)

(defn- with-probe
  "Registers a behavior that only counts its runs, and hands `f` the counter."
  [f]
  (let [runs (atom [])]
    (behaviors/register! {:attribute     probe-attribute
                          :default-event :event/input
                          :listener      (fn [_e payload _el]
                                           (swap! runs conj
                                             payload))})
    (try
      (f runs)
      (finally (swap! behaviors/registry dissoc
                 probe-attribute)))))

(deftest runs-on-every-event-without-debounce-test
  (with-probe (fn [runs]
                (with-html [el [:input {probe-attribute "{:do :probe}"}]]
                           (sut/mount-el! el)
                           (tu/fire! el "input")
                           (tu/fire! el "input")
                           (is (= 2 (count @runs)))))))

(deftest debounce-waits-for-the-events-to-stop-test
  (let [clock (tu/fake-timers)]
    (try
      (with-probe (fn [runs]
                    (with-html
                      [el
                       [:input {probe-attribute "{:do :probe :debounce 300}"}]]
                      (sut/mount-el! el)
                      (tu/fire! el "input")
                      (.tick clock 200)
                      (tu/fire! el "input")
                      (.tick clock 200)
                      (is (= 0 (count @runs))
                          "a second event inside the window restarts the wait")
                      (.tick clock 100)
                      (is (= 1 (count @runs)) "and only the last event runs"))))
      (finally (.restore clock)))))

(deftest debounce-lets-the-event-reach-ancestors-test
  (let [clock (tu/fake-timers)]
    (try
      (with-probe (fn [_runs]
                    (with-html [root
                                [:div
                                 [:input {probe-attribute
                                          "{:do :probe :debounce 100}"}]]]
                               (let [input (.querySelector root "input")
                                     heard (atom false)]
                                 (.addEventListener root
                                                    "input"
                                                    #(reset! heard true))
                                 (sut/mount-el! root)
                                 (tu/fire! input "input")
                                 (is @heard)))))
      (finally (.restore clock)))))

(deftest debounce-runs-again-after-its-window-test
  (let [clock (tu/fake-timers)]
    (try
      (with-probe (fn [runs]
                    (with-html [el
                                [:input {probe-attribute
                                         "{:do :probe :debounce 100}"}]]
                               (sut/mount-el! el)
                               (tu/fire! el "input")
                               (.tick clock 150)
                               (tu/fire! el "input")
                               (.tick clock 150)
                               (is (= 2 (count @runs))))))
      (finally (.restore clock)))))

(deftest debounce-reads-the-payload-at-event-time-test
  (let [clock (tu/fake-timers)]
    (try
      (with-probe (fn [runs]
                    (with-html [el
                                [:input {probe-attribute
                                         "{:do :first :debounce 100}"}]]
                               (sut/mount-el! el)
                               (.setAttribute el
                                              "rhizome_core___probe"
                                              "{:do :second :debounce 100}")
                               (tu/fire! el "input")
                               (.tick clock 150)
                               (is (= [{:do       :second
                                        :debounce 100}]
                                      @runs)))))
      (finally (.restore clock)))))
